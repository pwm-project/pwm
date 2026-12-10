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

package password.pwm.http.servlet.forgottenpw;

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
import password.pwm.config.option.IdentityVerificationMethod;
import password.pwm.config.stored.StoredConfigurationFactory;
import password.pwm.config.stored.StoredConfigurationModifier;
import password.pwm.config.value.BooleanValue;
import password.pwm.config.value.StringValue;
import password.pwm.config.value.data.FormConfiguration;
import password.pwm.error.ErrorInformation;
import password.pwm.error.PwmError;
import password.pwm.error.PwmUnrecoverableException;
import password.pwm.http.PwmRequest;
import password.pwm.http.PwmRequestContext;
import password.pwm.http.PwmSession;
import password.pwm.http.bean.ForgottenPasswordBean;
import password.pwm.http.bean.PwmSessionBean;
import password.pwm.http.state.SessionStateService;
import password.pwm.svc.intruder.IntruderManager;
import password.pwm.svc.sessiontrack.SessionTrackService;
import password.pwm.util.logging.PwmLogLevel;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Forgotten password ATTRIBUTES verification must require a correct value for every configured attribute.
 */
public class ForgottenPasswordAttributeVerificationTest
{
    private static final String ATTR_EMPLOYEE_NUMBER = "employeeNumber";
    private static final String ATTR_EMPLOYEE_NUMBER_VALUE = "100001";
    private static final String ATTR_DEPARTMENT = "departmentNumber";
    private static final String ATTR_DEPARTMENT_VALUE = "42";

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

    // failed verification is padded to at least this long so a real and a bogus user take the same time
    private static final long MIN_FAILURE_MS = 300;

    private TestPwmApplication pwmApplication;
    private PwmRequestContext pwmRequestContext;

    // the error thrown by the last state machine applyFormValues, which the REST service returns to the caller
    private ErrorInformation stateMachineError;

    @Before
    public void setUp() throws Exception
    {
        final StoredConfigurationModifier modifier = StoredConfigurationModifier.newModifier( StoredConfigurationFactory.newConfig() );
        modifier.writeSetting( PwmSetting.EVENTS_JAVA_STDOUT_LEVEL, null, new StringValue( PwmLogLevel.FATAL.toString() ), null );
        modifier.writeSetting( PwmSetting.SECURITY_SIMULATE_LDAP_BAD_PASSWORD, null, BooleanValue.of( false ), null );

        final PwmEnvironment pwmEnvironment = PwmEnvironment.builder()
                .config( new Configuration( modifier.newStoredConfiguration() ) )
                .applicationPath( temporaryFolder.newFolder() )
                .applicationMode( PwmApplicationMode.READ_ONLY )
                .internalRuntimeInstance( true )
                .build();

        pwmApplication = new TestPwmApplication( pwmEnvironment );
        pwmRequestContext = new PwmRequestContext( pwmApplication, SESSION_LABEL, Locale.ENGLISH, null );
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
    public void testStateMachineOmittedAttributeIsIgnored() throws Exception
    {
        final ForgottenPasswordBean bean = applyStateMachineForm( employeeNumberForm(), Collections.emptyMap() );
        assertNotSatisfiedWithoutIntruderMark( bean );
    }

    @Test
    public void testStateMachinePartiallyOmittedAttributesIsNotSatisfied() throws Exception
    {
        final ForgottenPasswordBean bean = applyStateMachineForm(
                employeeNumberAndDepartmentForm(),
                Collections.singletonMap( ATTR_EMPLOYEE_NUMBER, ATTR_EMPLOYEE_NUMBER_VALUE ) );
        assertNotSatisfied( bean );
    }

    @Test
    public void testStateMachineEmptyAttributeValueIsNotSatisfied() throws Exception
    {
        final ForgottenPasswordBean bean = applyStateMachineForm( employeeNumberForm(), Collections.singletonMap( ATTR_EMPLOYEE_NUMBER, "" ) );
        assertNotSatisfied( bean );
    }

    @Test
    public void testStateMachineIncorrectAttributeIsNotSatisfied() throws Exception
    {
        final ForgottenPasswordBean bean = applyStateMachineForm( employeeNumberForm(), Collections.singletonMap( ATTR_EMPLOYEE_NUMBER, "999999" ) );
        assertNotSatisfied( bean );
    }

    @Test
    public void testStateMachineCorrectAttributesAreSatisfied() throws Exception
    {
        final ForgottenPasswordBean bean = applyStateMachineForm( employeeNumberAndDepartmentForm(), LDAP_VALUES );
        assertSatisfied( bean );
    }

    @Test
    public void testServletOmittedAttributeIsIgnored() throws Exception
    {
        final ForgottenPasswordBean bean = makeBean( employeeNumberForm() );
        invokeServletCheckAttributes( bean, Collections.emptyMap() );
        assertIgnored( bean );
    }

    @Test
    public void testServletPartiallyOmittedAttributesIsNotSatisfied() throws Exception
    {
        final ForgottenPasswordBean bean = makeBean( employeeNumberAndDepartmentForm() );
        invokeServletCheckAttributes( bean, Collections.singletonMap( ATTR_EMPLOYEE_NUMBER, ATTR_EMPLOYEE_NUMBER_VALUE ) );
        assertNotSatisfied( bean );
    }

    @Test
    public void testServletIncorrectAttributeIsNotSatisfied() throws Exception
    {
        final ForgottenPasswordBean bean = makeBean( employeeNumberForm() );
        invokeServletCheckAttributes( bean, Collections.singletonMap( ATTR_EMPLOYEE_NUMBER, "999999" ) );
        assertNotSatisfied( bean );
    }

    @Test
    public void testServletCorrectAttributesAreSatisfied() throws Exception
    {
        final ForgottenPasswordBean bean = makeBean( employeeNumberAndDepartmentForm() );
        invokeServletCheckAttributes( bean, LDAP_VALUES );
        assertSatisfied( bean );
    }

    @Test
    public void testStateMachineAttributeNotOnFormIsIgnored() throws Exception
    {
        final ForgottenPasswordBean bean = applyStateMachineForm( employeeNumberForm(), Collections.singletonMap( ATTR_DEPARTMENT, ATTR_DEPARTMENT_VALUE ) );
        assertNotSatisfiedWithoutIntruderMark( bean );
    }

    @Test
    public void testServletAttributeNotOnFormIsIgnored() throws Exception
    {
        final ForgottenPasswordBean bean = makeBean( employeeNumberForm() );
        invokeServletCheckAttributes( bean, Collections.singletonMap( ATTR_DEPARTMENT, ATTR_DEPARTMENT_VALUE ) );
        assertIgnored( bean );
    }

    @Test
    public void testVerifyAttributesEmptyFormIsNotVerified() throws Exception
    {
        final ForgottenPasswordBean bean = makeBean( Collections.emptyList() );
        Assert.assertFalse( ForgottenPasswordUtil.verifyAttributes( pwmRequestContext, bean, LDAP_VALUES ) );
    }

    @Test
    public void testStateMachineEmptyFormIsNotSatisfied() throws Exception
    {
        final ForgottenPasswordBean bean = applyStateMachineForm( Collections.emptyList(), LDAP_VALUES );
        assertNotSatisfiedWithoutIntruderMark( bean );
    }

    @Test
    public void testServletEmptyFormIsNotSatisfied() throws Exception
    {
        final ForgottenPasswordBean bean = makeBean( Collections.emptyList() );
        invokeServletCheckAttributes( bean, LDAP_VALUES );
        assertNotSatisfiedWithoutIntruderMark( bean );
    }

    @Test
    public void testVerifyAttributesNoUserIsNotVerified() throws Exception
    {
        final ForgottenPasswordBean bean = makeBean( employeeNumberForm() );
        bean.setUserIdentity( null );
        Assert.assertFalse( ForgottenPasswordUtil.verifyAttributes( pwmRequestContext, bean, LDAP_VALUES ) );
    }

    @Test
    public void testServletNoUserIsNotSatisfied() throws Exception
    {
        final ForgottenPasswordBean bean = makeBean( employeeNumberForm() );
        bean.setUserIdentity( null );
        invokeServletCheckAttributes( bean, LDAP_VALUES );
        assertNotSatisfiedWithoutIntruderMark( bean );
    }

    @Test
    public void testStateMachineBogusUserIsRejected() throws Exception
    {
        final ForgottenPasswordStateMachine stateMachine = new ForgottenPasswordStateMachine( pwmRequestContext, makeBogusUserBean() );

        final PwmUnrecoverableException e = Assert.assertThrows( PwmUnrecoverableException.class,
                () -> stateMachine.applyFormValues( new HashMap<>( LDAP_VALUES ) ) );

        Assert.assertEquals( PwmError.ERROR_INCORRECT_RESPONSE, e.getError() );
        Assert.assertFalse( stateMachine.getForgottenPasswordBean().getProgress().getSatisfiedMethods().contains( IdentityVerificationMethod.ATTRIBUTES ) );
        Assert.assertEquals( "bogus user search values must be marked as an intruder attempt",
                1, pwmApplication.intruderManager.attributeMarks );
    }

    @Test
    public void testServletBogusUserIsRejected() throws Exception
    {
        final ForgottenPasswordBean bean = makeBogusUserBean();
        bean.getProgress().setInProgressVerificationMethod( null );

        invokeServletCheckAttributes( bean, LDAP_VALUES );

        Assert.assertNotNull( bean.getLastError() );
        Assert.assertEquals( PwmError.ERROR_INCORRECT_RESPONSE, bean.getLastError().getError() );
        Assert.assertEquals( IdentityVerificationMethod.ATTRIBUTES, bean.getProgress().getInProgressVerificationMethod() );
        Assert.assertFalse( bean.getProgress().getSatisfiedMethods().contains( IdentityVerificationMethod.ATTRIBUTES ) );
        Assert.assertEquals( "bogus user search values must be marked as an intruder attempt",
                1, pwmApplication.intruderManager.attributeMarks );
    }

    @Test
    public void testStateMachineBogusUserWithoutValuesIsIgnored() throws Exception
    {
        final ForgottenPasswordStateMachine stateMachine = new ForgottenPasswordStateMachine( pwmRequestContext, makeBogusUserBean() );

        stateMachine.applyFormValues( new HashMap<>( Collections.singletonMap( ATTR_DEPARTMENT, ATTR_DEPARTMENT_VALUE ) ) );

        Assert.assertFalse( stateMachine.getForgottenPasswordBean().getProgress().getSatisfiedMethods().contains( IdentityVerificationMethod.ATTRIBUTES ) );
        Assert.assertEquals( "a bogus user submit without values must be ignored the same as for a real user",
                0, pwmApplication.intruderManager.attributeMarks );
    }

    @Test
    public void testServletBogusUserWithoutValuesIsIgnored() throws Exception
    {
        final ForgottenPasswordBean bean = makeBogusUserBean();
        bean.getProgress().setInProgressVerificationMethod( null );

        invokeServletCheckAttributes( bean, Collections.emptyMap() );

        Assert.assertNull( "a bogus user submit without values must not set an error", bean.getLastError() );
        Assert.assertEquals( IdentityVerificationMethod.ATTRIBUTES, bean.getProgress().getInProgressVerificationMethod() );
        Assert.assertFalse( bean.getProgress().getSatisfiedMethods().contains( IdentityVerificationMethod.ATTRIBUTES ) );
        Assert.assertEquals( 0, pwmApplication.intruderManager.attributeMarks );
    }

    @Test
    public void testServletEmptyAttributeValueIsNotSatisfied() throws Exception
    {
        final ForgottenPasswordBean bean = makeBean( employeeNumberForm() );
        invokeServletCheckAttributes( bean, Collections.singletonMap( ATTR_EMPLOYEE_NUMBER, "" ) );
        assertNotSatisfied( bean );
    }

    @Test
    public void testStateMachineOmittedRequiredAttributeIsIgnored() throws Exception
    {
        final ForgottenPasswordBean bean = applyStateMachineForm( requiredEmployeeNumberForm(), Collections.emptyMap() );
        assertNotSatisfiedWithoutIntruderMark( bean );
    }

    @Test
    public void testServletOmittedRequiredAttributeIsIgnored() throws Exception
    {
        final ForgottenPasswordBean bean = makeBean( requiredEmployeeNumberForm() );
        invokeServletCheckAttributes( bean, Collections.emptyMap() );
        assertIgnored( bean );
    }

    @Test
    public void testStateMachineCorrectThenIncorrectAttributeIsNotSatisfied() throws Exception
    {
        final Map<String, String> formData = new HashMap<>();
        formData.put( ATTR_EMPLOYEE_NUMBER, ATTR_EMPLOYEE_NUMBER_VALUE );
        formData.put( ATTR_DEPARTMENT, "99" );
        final ForgottenPasswordBean bean = applyStateMachineForm( employeeNumberAndDepartmentForm(), formData );
        assertNotSatisfied( bean );
    }

    @Test
    public void testStateMachineIncorrectThenCorrectAttributeIsNotSatisfied() throws Exception
    {
        final Map<String, String> formData = new HashMap<>();
        formData.put( ATTR_EMPLOYEE_NUMBER, "999999" );
        formData.put( ATTR_DEPARTMENT, ATTR_DEPARTMENT_VALUE );
        final ForgottenPasswordBean bean = applyStateMachineForm( employeeNumberAndDepartmentForm(), formData );
        assertNotSatisfied( bean );
    }

    @Test
    public void testServletCorrectThenIncorrectAttributeIsNotSatisfied() throws Exception
    {
        final ForgottenPasswordBean bean = makeBean( employeeNumberAndDepartmentForm() );
        final Map<String, String> requestParams = new HashMap<>();
        requestParams.put( ATTR_EMPLOYEE_NUMBER, ATTR_EMPLOYEE_NUMBER_VALUE );
        requestParams.put( ATTR_DEPARTMENT, "99" );
        invokeServletCheckAttributes( bean, requestParams );
        assertNotSatisfied( bean );
    }

    @Test
    public void testStateMachineIncorrectAttributeIsRejected() throws Exception
    {
        final ForgottenPasswordStateMachine stateMachine = new ForgottenPasswordStateMachine( pwmRequestContext, makeBean( employeeNumberForm() ) );

        // a real user's wrong answer must be returned as an error the same as a bogus user's, see testStateMachineBogusUserIsRejected
        final PwmUnrecoverableException e = Assert.assertThrows( PwmUnrecoverableException.class,
                () -> stateMachine.applyFormValues( new HashMap<>( Collections.singletonMap( ATTR_EMPLOYEE_NUMBER, "999999" ) ) ) );

        Assert.assertEquals( PwmError.ERROR_INCORRECT_RESPONSE, e.getError() );
    }

    @Test
    public void testStateMachineIncorrectAttributeIsDelayed() throws Exception
    {
        final Instant start = Instant.now();
        applyStateMachineForm( employeeNumberForm(), Collections.singletonMap( ATTR_EMPLOYEE_NUMBER, "999999" ) );
        assertDelayed( start );
    }

    @Test
    public void testStateMachineBogusUserIsDelayed() throws Exception
    {
        final ForgottenPasswordStateMachine stateMachine = new ForgottenPasswordStateMachine( pwmRequestContext, makeBogusUserBean() );

        final Instant start = Instant.now();
        Assert.assertThrows( PwmUnrecoverableException.class, () -> stateMachine.applyFormValues( new HashMap<>( LDAP_VALUES ) ) );
        assertDelayed( start );
    }

    @Test
    public void testServletIncorrectAttributeIsDelayed() throws Exception
    {
        final ForgottenPasswordBean bean = makeBean( employeeNumberForm() );

        final Instant start = Instant.now();
        invokeServletCheckAttributes( bean, Collections.singletonMap( ATTR_EMPLOYEE_NUMBER, "999999" ) );
        assertDelayed( start );
    }

    @Test
    public void testServletBogusUserIsDelayed() throws Exception
    {
        final ForgottenPasswordBean bean = makeBogusUserBean();

        final Instant start = Instant.now();
        invokeServletCheckAttributes( bean, LDAP_VALUES );
        assertDelayed( start );
    }

    @Test
    public void testServletBogusUserMarksAddressAndSession() throws Exception
    {
        final ForgottenPasswordBean bean = makeBogusUserBean();
        invokeServletCheckAttributes( bean, LDAP_VALUES );

        // a real user's failure marks the address and session, so a bogus user's must too or the lockout would differ
        Assert.assertEquals( 1, pwmApplication.intruderManager.addressAndSessionMarks );
    }

    private static void assertDelayed( final Instant start )
    {
        final long elapsedMs = Duration.between( start, Instant.now() ).toMillis();
        Assert.assertTrue( "failed verification must be delayed, took " + elapsedMs + "ms", elapsedMs >= MIN_FAILURE_MS );
    }

    private void assertNotSatisfied( final ForgottenPasswordBean bean )
    {
        Assert.assertFalse( "ATTRIBUTES verification must not be satisfied without a correct value for every attribute",
                bean.getProgress().getSatisfiedMethods().contains( IdentityVerificationMethod.ATTRIBUTES ) );
        Assert.assertEquals( "failed attribute verification must be marked as an intruder attempt against the user",
                1, pwmApplication.intruderManager.userIdentityMarks );

        final ErrorInformation error = bean.getLastError() != null ? bean.getLastError() : stateMachineError;
        Assert.assertNotNull( "failed attribute verification must return an error", error );
        Assert.assertEquals( PwmError.ERROR_INCORRECT_RESPONSE, error.getError() );
    }

    private void assertNotSatisfiedWithoutIntruderMark( final ForgottenPasswordBean bean )
    {
        Assert.assertFalse( "ATTRIBUTES verification must not be satisfied when there is nothing to verify",
                bean.getProgress().getSatisfiedMethods().contains( IdentityVerificationMethod.ATTRIBUTES ) );
        Assert.assertEquals( 0, pwmApplication.intruderManager.userIdentityMarks );
        Assert.assertNull( "nothing to verify must not return an error", stateMachineError );
    }

    private void assertIgnored( final ForgottenPasswordBean bean )
    {
        assertNotSatisfiedWithoutIntruderMark( bean );
        Assert.assertNull( "a submit without any attribute values must not set an error", bean.getLastError() );
    }

    private void assertSatisfied( final ForgottenPasswordBean bean )
    {
        Assert.assertTrue( "correct attribute values must satisfy ATTRIBUTES verification",
                bean.getProgress().getSatisfiedMethods().contains( IdentityVerificationMethod.ATTRIBUTES ) );
        Assert.assertEquals( 0, pwmApplication.intruderManager.userIdentityMarks );
    }

    private static FormConfiguration attributeFormItem( final String name )
    {
        // required=false matches rows created by the config editor for challenge.requiredAttributes
        return attributeFormItem( name, false );
    }

    private static FormConfiguration attributeFormItem( final String name, final boolean required )
    {
        return FormConfiguration.builder()
                .name( name )
                .type( FormConfiguration.Type.text )
                .required( required )
                .labels( Collections.singletonMap( "", name ) )
                .build();
    }

    private static List<FormConfiguration> requiredEmployeeNumberForm()
    {
        return Collections.singletonList( attributeFormItem( ATTR_EMPLOYEE_NUMBER, true ) );
    }

    private static List<FormConfiguration> employeeNumberForm()
    {
        return Collections.singletonList( attributeFormItem( ATTR_EMPLOYEE_NUMBER ) );
    }

    private static List<FormConfiguration> employeeNumberAndDepartmentForm()
    {
        return Arrays.asList( attributeFormItem( ATTR_EMPLOYEE_NUMBER ), attributeFormItem( ATTR_DEPARTMENT ) );
    }

    private static ForgottenPasswordBean makeBean( final List<FormConfiguration> attributeForm )
    {
        final ForgottenPasswordBean bean = new ForgottenPasswordBean();
        bean.setUserIdentity( USER_IDENTITY );
        bean.setUserLocale( Locale.ENGLISH );
        bean.setForgottenPasswordProfileID( "default" );
        bean.setAttributeForm( attributeForm );

        // a second required method keeps the state machine in the verification stage after ATTRIBUTES is satisfied
        bean.setRecoveryFlags( new ForgottenPasswordBean.RecoveryFlags(
                false,
                EnumSet.of( IdentityVerificationMethod.ATTRIBUTES, IdentityVerificationMethod.TOKEN ),
                Collections.emptySet(),
                0 ) );
        bean.getProgress().setInProgressVerificationMethod( IdentityVerificationMethod.ATTRIBUTES );
        return bean;
    }

    private static ForgottenPasswordBean makeBogusUserBean()
    {
        final ForgottenPasswordBean bean = makeBean( employeeNumberForm() );
        bean.setUserIdentity( null );
        bean.setBogusUser( true );
        bean.setUserSearchValues( Collections.singletonMap( "cn", "nobody" ) );
        return bean;
    }

    private ForgottenPasswordBean applyStateMachineForm( final List<FormConfiguration> attributeForm, final Map<String, String> formData )
            throws PwmUnrecoverableException
    {
        final ForgottenPasswordStateMachine stateMachine = new ForgottenPasswordStateMachine( pwmRequestContext, makeBean( attributeForm ) );
        try
        {
            stateMachine.applyFormValues( new HashMap<>( formData ) );
        }
        catch ( final PwmUnrecoverableException e )
        {
            stateMachineError = e.getErrorInformation();
        }
        return stateMachine.getForgottenPasswordBean();
    }

    private void invokeServletCheckAttributes( final ForgottenPasswordBean bean, final Map<String, String> requestParams )
            throws Exception
    {
        pwmApplication.setForgottenPasswordBean( bean );

        final PwmSession pwmSession = PwmSession.createPwmSession( pwmApplication );

        // a PwmRequest requires a live servlet request, so it is mocked
        final PwmRequest pwmRequest = Mockito.mock( PwmRequest.class );
        Mockito.when( pwmRequest.getPwmSession() ).thenReturn( pwmSession );
        Mockito.when( pwmRequest.getPwmApplication() ).thenReturn( pwmApplication );
        Mockito.when( pwmRequest.getPwmRequestContext() ).thenReturn( pwmRequestContext );
        Mockito.when( pwmRequest.getConfig() ).thenReturn( pwmApplication.getConfig() );
        Mockito.when( pwmRequest.getLabel() ).thenReturn( SESSION_LABEL );
        Mockito.when( pwmRequest.getLocale() ).thenReturn( Locale.ENGLISH );
        Mockito.when( pwmRequest.getRequestStartTime() ).thenReturn( Instant.now() );
        Mockito.when( pwmRequest.readParametersAsMap() ).thenReturn( new HashMap<>( requestParams ) );

        final Method method = ForgottenPasswordServlet.class.getDeclaredMethod( "processCheckAttributes", PwmRequest.class );
        method.setAccessible( true );
        try
        {
            method.invoke( new ForgottenPasswordServlet(), pwmRequest );
        }
        catch ( final InvocationTargetException e )
        {
            if ( e.getCause() instanceof Exception )
            {
                throw ( Exception ) e.getCause();
            }
            throw e;
        }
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

    // returns a stub ldap user, holds the session's forgotten password bean and records intruder attempts; services
    // that do not start for an internal runtime instance are replaced here
    private static class TestPwmApplication extends PwmApplication
    {
        private ForgottenPasswordBean forgottenPasswordBean;

        private final TestIntruderManager intruderManager = new TestIntruderManager();

        private final SessionTrackService sessionTrackService = new SessionTrackService()
        {
            @Override
            public String generateNewSessionID()
            {
                return "test";
            }
        };

        private final SessionStateService sessionStateService = new SessionStateService()
        {
            @Override
            public <E extends PwmSessionBean> E getBean( final PwmRequest pwmRequest, final Class<E> theClass )
            {
                return theClass.cast( forgottenPasswordBean );
            }
        };

        TestPwmApplication( final PwmEnvironment pwmEnvironment ) throws PwmUnrecoverableException
        {
            super( pwmEnvironment );
        }

        void setForgottenPasswordBean( final ForgottenPasswordBean forgottenPasswordBean )
        {
            this.forgottenPasswordBean = forgottenPasswordBean;
        }

        @Override
        public ChaiUser getProxiedChaiUser( final UserIdentity userIdentity )
        {
            return makeChaiUser();
        }

        @Override
        public SessionStateService getSessionStateService()
        {
            // called during super construction before this subclass's fields are initialized
            return sessionStateService == null ? super.getSessionStateService() : sessionStateService;
        }

        @Override
        public SessionTrackService getSessionTrackService()
        {
            return sessionTrackService == null ? super.getSessionTrackService() : sessionTrackService;
        }

        @Override
        public IntruderManager getIntruderManager()
        {
            return intruderManager == null ? super.getIntruderManager() : intruderManager;
        }
    }

    private static class TestIntruderManager extends IntruderManager
    {
        private int userIdentityMarks;
        private int attributeMarks;
        private int addressAndSessionMarks;

        @Override
        public Convenience convenience()
        {
            return new TestConvenience();
        }

        private class TestConvenience extends Convenience
        {
            @Override
            public void markUserIdentity( final UserIdentity userIdentity, final SessionLabel sessionLabel )
            {
                userIdentityMarks++;
            }

            @Override
            public void markUserIdentity( final UserIdentity userIdentity, final PwmRequest pwmRequest )
            {
                userIdentityMarks++;
            }

            @Override
            public void markAttributes( final Map<FormConfiguration, String> formValues, final SessionLabel sessionLabel )
            {
                attributeMarks++;
            }

            @Override
            public void markAddressAndSession( final PwmRequest pwmRequest )
            {
                addressAndSessionMarks++;
            }
        }
    }
}
