/*
 * Password Management Servlets (PWM)
 * http://www.pwm-project.org
 *
 * Copyright (c) 2006-2009 Novell, Inc.
 * Copyright (c) 2009-2023 The PWM Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package password.pwm.svc.token;

import org.junit.After;
import org.junit.Assert;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.mockito.ArgumentMatchers;
import org.mockito.Mockito;
import password.pwm.PwmApplication;
import password.pwm.PwmApplicationMode;
import password.pwm.bean.SessionLabel;
import password.pwm.bean.UserIdentity;
import password.pwm.config.Configuration;
import password.pwm.config.PwmSetting;
import password.pwm.config.option.TokenStorageMethod;
import password.pwm.config.stored.StoredConfigurationFactory;
import password.pwm.config.stored.StoredConfigurationModifier;
import password.pwm.config.value.StringValue;
import password.pwm.error.PwmOperationalException;
import password.pwm.http.PwmRequestContext;
import password.pwm.svc.PwmService;
import password.pwm.svc.event.AuditService;
import password.pwm.util.java.TimeDuration;
import password.pwm.util.localdb.LocalDB;
import password.pwm.util.localdb.LocalDBFactory;
import password.pwm.util.localdb.TestHelper;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Verifies one-time token semantics: a stored token may be successfully claimed by at most one request,
 * including when the same token is submitted by concurrent requests.
 */
public class TokenServiceClaimTest
{
    private static final int CONCURRENT_REQUESTS = 8;

    @Rule
    public TemporaryFolder temporaryFolder = new TemporaryFolder();

    private PwmApplication pwmApplication;
    private LocalDB localDB;
    private TokenService tokenService;
    private PwmRequestContext pwmRequestContext;

    @Before
    public void setUp() throws Exception
    {
        // test PwmApplication instances run read-only without a LocalDB, so supply a writable LocalDB and
        // running mode for the token service while keeping the real configuration and crypto services.
        final StoredConfigurationModifier modifier = StoredConfigurationModifier.newModifier( StoredConfigurationFactory.newConfig() );
        modifier.writeSetting( PwmSetting.TOKEN_STORAGEMETHOD, null, new StringValue( TokenStorageMethod.STORE_LOCALDB.name() ), null );
        final Configuration configuration = new Configuration( modifier.newStoredConfiguration() );
        final PwmApplication testApplication = TestHelper.makeTestPwmApplication( temporaryFolder.newFolder(), configuration );
        localDB = LocalDBFactory.getInstance( temporaryFolder.newFolder( "localdb" ), false, null, null );
        tokenService = new TokenService();

        pwmApplication = Mockito.spy( testApplication );
        Mockito.doReturn( localDB ).when( pwmApplication ).getLocalDB();
        Mockito.doReturn( PwmApplicationMode.RUNNING ).when( pwmApplication ).getApplicationMode();
        Mockito.doReturn( tokenService ).when( pwmApplication ).getTokenService();
        Mockito.doReturn( Mockito.mock( AuditService.class ) ).when( pwmApplication ).getAuditManager();

        tokenService.init( pwmApplication );
        Assert.assertEquals( "token service must be open for this test", PwmService.STATUS.OPEN, tokenService.status() );
        Assert.assertTrue( "test expects localDB token storage", readTokenMachine() instanceof DataStoreTokenMachine );

        pwmRequestContext = Mockito.mock( PwmRequestContext.class );
        Mockito.when( pwmRequestContext.getSessionLabel() ).thenReturn( SessionLabel.TOKEN_SESSION_LABEL );
    }

    @After
    public void tearDown() throws Exception
    {
        if ( tokenService != null )
        {
            tokenService.close();
        }
        if ( localDB != null )
        {
            localDB.close();
        }
        if ( pwmApplication != null )
        {
            pwmApplication.shutdown();
        }
    }

    @Test
    public void testTokenCanOnlyBeClaimedOnce() throws Exception
    {
        final String tokenKey = issueToken();

        final TokenPayload payload = claim( tokenKey );
        Assert.assertNotNull( payload );

        Assert.assertThrows( PwmOperationalException.class, () -> claim( tokenKey ) );
    }

    @Test
    public void testRemoveTokenReportsWhetherTokenWasRemoved() throws Exception
    {
        final String tokenKey = issueToken();
        final TokenMachine tokenMachine = readTokenMachine();
        final TokenKey key = tokenMachine.keyFromKey( tokenKey );

        Assert.assertTrue( tokenMachine.removeToken( key ) );
        Assert.assertFalse( "second remove of same token must report nothing removed", tokenMachine.removeToken( key ) );
    }

    @Test
    public void testConcurrentClaimsOnlyOneSucceeds() throws Exception
    {
        final String tokenKey = issueToken();
        installSlowRetrieveTokenMachine();

        final AtomicInteger successes = runConcurrentClaims( tokenKey );

        Assert.assertEquals( "exactly one concurrent request may claim a one-time token", 1, successes.get() );
    }

    @Test
    public void testConcurrentRemovesOnlyOneSucceeds() throws Exception
    {
        final String tokenKey = issueToken();
        final TokenMachine tokenMachine = readTokenMachine();
        final TokenKey key = tokenMachine.keyFromKey( tokenKey );

        final AtomicInteger successes = runConcurrently( () -> tokenMachine.removeToken( key ) );

        Assert.assertEquals( "exactly one concurrent remove may report the token as removed", 1, successes.get() );
    }

    private String issueToken() throws Exception
    {
        final UserIdentity userIdentity = UserIdentity.createUserIdentity( "cn=testuser,o=test", "default" );
        final TokenPayload tokenPayload = tokenService.createTokenPayload(
                TokenType.FORGOTTEN_PW,
                TimeDuration.HOUR,
                Collections.emptyMap(),
                userIdentity,
                null
        );
        return tokenService.generateNewToken( tokenPayload, SessionLabel.TOKEN_SESSION_LABEL );
    }

    private TokenPayload claim( final String tokenKey ) throws Exception
    {
        // a null session identity (token entered before user is identified) avoids ldap lookups on failure.
        return tokenService.processUserEnteredCode(
                pwmRequestContext,
                null,
                TokenType.FORGOTTEN_PW,
                tokenKey,
                TokenService.TokenEntryType.unauthenticated
        );
    }

    private AtomicInteger runConcurrentClaims( final String tokenKey ) throws Exception
    {
        return runConcurrently( () -> claim( tokenKey ) != null );
    }

    private AtomicInteger runConcurrently( final Callable<Boolean> task ) throws Exception
    {
        final ExecutorService executor = Executors.newFixedThreadPool( CONCURRENT_REQUESTS );
        final CountDownLatch startGate = new CountDownLatch( 1 );
        final AtomicInteger successes = new AtomicInteger();
        final List<Future<?>> futures = new ArrayList<>();
        try
        {
            for ( int i = 0; i < CONCURRENT_REQUESTS; i++ )
            {
                futures.add( executor.submit( () ->
                {
                    startGate.await();
                    try
                    {
                        if ( task.call() )
                        {
                            successes.incrementAndGet();
                        }
                    }
                    catch ( final PwmOperationalException e )
                    {
                        // expected for every request that loses the claim
                    }
                    return null;
                } ) );
            }

            startGate.countDown();
            for ( final Future<?> future : futures )
            {
                future.get( 60, TimeUnit.SECONDS );
            }
        }
        finally
        {
            executor.shutdownNow();
        }
        return successes;
    }

    /**
     * Widens the window between reading a token and removing it, so every concurrent request reads and
     * validates the token before any of them removes it.  Only the atomic remove in storage can then
     * prevent more than one request from claiming it.
     */
    private void installSlowRetrieveTokenMachine() throws Exception
    {
        final TokenMachine slowMachine = Mockito.spy( readTokenMachine() );
        Mockito.doAnswer( invocation ->
        {
            final Object result = invocation.callRealMethod();
            Thread.sleep( 250 );
            return result;
        } ).when( slowMachine ).retrieveToken( ArgumentMatchers.any(), ArgumentMatchers.any() );
        tokenMachineField().set( tokenService, slowMachine );
    }

    private TokenMachine readTokenMachine() throws Exception
    {
        return ( TokenMachine ) tokenMachineField().get( tokenService );
    }

    private static Field tokenMachineField() throws NoSuchFieldException
    {
        final Field field = TokenService.class.getDeclaredField( "tokenMachine" );
        field.setAccessible( true );
        return field;
    }
}
