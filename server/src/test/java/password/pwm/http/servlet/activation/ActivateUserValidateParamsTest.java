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

package password.pwm.http.servlet.activation;

import com.novell.ldapchai.ChaiUser;
import org.junit.After;
import org.junit.Assert;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.mockito.Mockito;
import password.pwm.PwmApplication;
import password.pwm.PwmApplicationMode;
import password.pwm.PwmEnvironment;
import password.pwm.bean.SessionLabel;
import password.pwm.bean.UserIdentity;
import password.pwm.config.Configuration;
import password.pwm.config.PwmSetting;
import password.pwm.config.stored.StoredConfigurationFactory;
import password.pwm.config.stored.StoredConfigurationModifier;
import password.pwm.config.value.StringValue;
import password.pwm.config.value.data.FormConfiguration;
import password.pwm.error.PwmDataValidationException;
import password.pwm.error.PwmError;
import password.pwm.error.PwmUnrecoverableException;
import password.pwm.http.PwmRequest;
import password.pwm.http.PwmSession;
import password.pwm.svc.sessiontrack.SessionTrackService;
import password.pwm.util.form.FormUtility;
import password.pwm.util.logging.PwmLogLevel;

import java.lang.reflect.Proxy;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Activation must compare every configured form attribute that is not part of the search filter.
 */
public class ActivateUserValidateParamsTest
{
    private static final String ATTR_CN = "cn";
    private static final String ATTR_EMPLOYEE_NUMBER = "employeeNumber";
    private static final String ATTR_EMPLOYEE_NUMBER_VALUE = "100001";
    private static final String ATTR_DEPARTMENT = "departmentNumber";
    private static final String ATTR_DEPARTMENT_VALUE = "42";

    private static final String SEARCH_FILTER = "(&(objectClass=person)(cn=%cn%))";

    private static final Map<String, String> LDAP_VALUES;

    static
    {
        final Map<String, String> ldapValues = new HashMap<>();
        ldapValues.put( ATTR_EMPLOYEE_NUMBER, ATTR_EMPLOYEE_NUMBER_VALUE );
        ldapValues.put( ATTR_DEPARTMENT, ATTR_DEPARTMENT_VALUE );
        LDAP_VALUES = Collections.unmodifiableMap( ldapValues );
    }

    private static final UserIdentity USER_IDENTITY = UserIdentity.createUserIdentity( "cn=alice,ou=users,o=test", "default" );
    private static final SessionLabel SESSION_LABEL = SessionLabel.builder().sessionID( "test" ).build();

    @Rule
    public TemporaryFolder temporaryFolder = new TemporaryFolder();

    private TestPwmApplication pwmApplication;

    @Before
    public void setUp() throws Exception
    {
        final StoredConfigurationModifier modifier = StoredConfigurationModifier.newModifier( StoredConfigurationFactory.newConfig() );
        modifier.writeSetting( PwmSetting.EVENTS_JAVA_STDOUT_LEVEL, null, new StringValue( PwmLogLevel.FATAL.toString() ), null );
        modifier.writeSetting( PwmSetting.ACTIVATE_USER_SEARCH_FILTER, null, new StringValue( SEARCH_FILTER ), null );

        final PwmEnvironment pwmEnvironment = PwmEnvironment.builder()
                .config( new Configuration( modifier.newStoredConfiguration() ) )
                .applicationPath( temporaryFolder.newFolder() )
                .applicationMode( PwmApplicationMode.READ_ONLY )
                .internalRuntimeInstance( true )
                .build();

        pwmApplication = new TestPwmApplication( pwmEnvironment );
    }

    @After
    public void tearDown()
    {
        if ( pwmApplication != null )
        {
            pwmApplication.shutdown();
        }
    }

    @Test
    public void testOmittedAttributeIsRejected() throws Exception
    {
        assertRejected( cnAndEmployeeNumberForm(), Collections.singletonMap( ATTR_CN, "alice" ) );
    }

    @Test
    public void testPartiallyOmittedAttributesIsRejected() throws Exception
    {
        final Map<String, String> requestParams = new HashMap<>();
        requestParams.put( ATTR_CN, "alice" );
        requestParams.put( ATTR_EMPLOYEE_NUMBER, ATTR_EMPLOYEE_NUMBER_VALUE );
        assertRejected( cnEmployeeNumberAndDepartmentForm(), requestParams );
    }

    @Test
    public void testEmptyAttributeValueIsRejected() throws Exception
    {
        final Map<String, String> requestParams = new HashMap<>();
        requestParams.put( ATTR_CN, "alice" );
        requestParams.put( ATTR_EMPLOYEE_NUMBER, "" );
        assertRejected( cnAndEmployeeNumberForm(), requestParams );
    }

    @Test
    public void testIncorrectAttributeIsRejected() throws Exception
    {
        final Map<String, String> requestParams = new HashMap<>();
        requestParams.put( ATTR_CN, "alice" );
        requestParams.put( ATTR_EMPLOYEE_NUMBER, "999999" );
        assertRejected( cnAndEmployeeNumberForm(), requestParams );
    }

    @Test
    public void testCorrectAttributesAreAccepted() throws Exception
    {
        final Map<String, String> requestParams = new HashMap<>( LDAP_VALUES );
        requestParams.put( ATTR_CN, "alice" );
        validate( cnEmployeeNumberAndDepartmentForm(), requestParams );
    }

    @Test
    public void testSearchFilterAttributeIsNotCompared() throws Exception
    {
        // cn is matched by the search filter, so it is not compared; the test ldap user has no cn value to compare
        final Map<String, String> requestParams = new HashMap<>();
        requestParams.put( ATTR_CN, "alice" );
        requestParams.put( ATTR_EMPLOYEE_NUMBER, ATTR_EMPLOYEE_NUMBER_VALUE );
        validate( cnAndEmployeeNumberForm(), requestParams );
    }

    private void assertRejected( final List<FormConfiguration> activationForm, final Map<String, String> requestParams )
    {
        final PwmDataValidationException e = Assert.assertThrows( PwmDataValidationException.class,
                () -> validate( activationForm, requestParams ) );
        Assert.assertEquals( PwmError.ERROR_ACTIVATION_VALIDATIONFAIL, e.getError() );
    }

    private void validate( final List<FormConfiguration> activationForm, final Map<String, String> requestParams )
            throws Exception
    {
        // request logging reads the session, so a real one is created before stubbing
        final PwmSession pwmSession = PwmSession.createPwmSession( pwmApplication );

        final PwmRequest pwmRequest = Mockito.mock( PwmRequest.class );
        Mockito.when( pwmRequest.getPwmApplication() ).thenReturn( pwmApplication );
        Mockito.when( pwmRequest.getPwmSession() ).thenReturn( pwmSession );
        Mockito.when( pwmRequest.getConfig() ).thenReturn( pwmApplication.getConfig() );
        Mockito.when( pwmRequest.getLabel() ).thenReturn( SESSION_LABEL );
        Mockito.when( pwmRequest.getLocale() ).thenReturn( Locale.ENGLISH );

        final Map<FormConfiguration, String> formValues = FormUtility.readFormValuesFromMap( requestParams, activationForm, Locale.ENGLISH );
        ActivateUserUtils.validateParamsAgainstLDAP( pwmRequest, activationForm, formValues, USER_IDENTITY );
    }

    private static FormConfiguration formItem( final String name, final boolean required )
    {
        return FormConfiguration.builder()
                .name( name )
                .type( FormConfiguration.Type.text )
                .required( required )
                .labels( Collections.singletonMap( "", name ) )
                .build();
    }

    private static List<FormConfiguration> cnAndEmployeeNumberForm()
    {
        return Arrays.asList( formItem( ATTR_CN, true ), formItem( ATTR_EMPLOYEE_NUMBER, false ) );
    }

    private static List<FormConfiguration> cnEmployeeNumberAndDepartmentForm()
    {
        return Arrays.asList( formItem( ATTR_CN, true ), formItem( ATTR_EMPLOYEE_NUMBER, false ), formItem( ATTR_DEPARTMENT, false ) );
    }

    private static ChaiUser makeChaiUser()
    {
        return ( ChaiUser ) Proxy.newProxyInstance(
                ChaiUser.class.getClassLoader(),
                new Class<?>[] {ChaiUser.class},
                ( proxy, method, args ) ->
                {
                    switch ( method.getName() )
                    {
                        case "compareStringAttribute":
                            return args[1].equals( LDAP_VALUES.get( ( String ) args[0] ) );

                        case "getEntryDN":
                            return USER_IDENTITY.getUserDN();

                        case "toString":
                            return "test ChaiUser " + USER_IDENTITY.getUserDN();

                        case "hashCode":
                            return System.identityHashCode( proxy );

                        case "equals":
                            return proxy == args[0];

                        default:
                            throw new UnsupportedOperationException( "test ChaiUser does not support " + method.getName() );
                    }
                } );
    }

    // returns the test ldap user in place of a proxied ldap connection; services that do not start for an
    // internal runtime instance are replaced here
    private static class TestPwmApplication extends PwmApplication
    {
        private final SessionTrackService sessionTrackService = new SessionTrackService()
        {
            @Override
            public String generateNewSessionID()
            {
                return "test";
            }
        };

        TestPwmApplication( final PwmEnvironment pwmEnvironment ) throws PwmUnrecoverableException
        {
            super( pwmEnvironment );
        }

        @Override
        public ChaiUser getProxiedChaiUser( final UserIdentity userIdentity )
        {
            return makeChaiUser();
        }

        @Override
        public SessionTrackService getSessionTrackService()
        {
            // called during super construction before this subclass's fields are initialized
            return sessionTrackService == null ? super.getSessionTrackService() : sessionTrackService;
        }
    }
}
