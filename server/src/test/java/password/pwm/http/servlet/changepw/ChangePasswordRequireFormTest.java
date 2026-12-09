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

package password.pwm.http.servlet.changepw;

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
import password.pwm.bean.LocalSessionStateBean;
import password.pwm.bean.LoginInfoBean;
import password.pwm.bean.SessionLabel;
import password.pwm.bean.UserIdentity;
import password.pwm.config.Configuration;
import password.pwm.config.PwmSetting;
import password.pwm.config.profile.ChangePasswordProfile;
import password.pwm.config.stored.StoredConfigurationFactory;
import password.pwm.config.stored.StoredConfigurationModifier;
import password.pwm.config.value.FormValue;
import password.pwm.config.value.StringValue;
import password.pwm.config.value.data.FormConfiguration;
import password.pwm.error.PwmDataValidationException;
import password.pwm.error.PwmUnrecoverableException;
import password.pwm.http.PwmRequest;
import password.pwm.http.PwmSession;
import password.pwm.http.SessionManager;
import password.pwm.http.bean.ChangePasswordBean;
import password.pwm.http.bean.PwmSessionBean;
import password.pwm.http.state.SessionStateService;
import password.pwm.ldap.UserInfoBean;
import password.pwm.svc.intruder.IntruderManager;
import password.pwm.util.logging.PwmLogLevel;

import java.lang.reflect.Proxy;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The change password "require form" must require a correct value for every configured attribute.
 */
public class ChangePasswordRequireFormTest
{
    private static final String ATTR_EMPLOYEE_NUMBER = "employeeNumber";
    private static final String ATTR_EMPLOYEE_NUMBER_VALUE = "100001";
    private static final String EMPLOYEE_NUMBER_LABEL = "Employee Number";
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

    private TestPwmApplication pwmApplication;

    @Before
    public void setUp() throws Exception
    {
        final StoredConfigurationModifier modifier = StoredConfigurationModifier.newModifier( StoredConfigurationFactory.newConfig() );
        modifier.writeSetting( PwmSetting.EVENTS_JAVA_STDOUT_LEVEL, null, new StringValue( PwmLogLevel.FATAL.toString() ), null );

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
    public void testOmittedAttributeIsIgnored() throws Exception
    {
        final ChangePasswordBean bean = processForm( employeeNumberForm(), Collections.emptyMap() );
        assertIgnored( bean );
    }

    @Test
    public void testPartiallyOmittedAttributesIsNotPassed() throws Exception
    {
        final ChangePasswordBean bean = processForm( employeeNumberAndDepartmentForm(), Collections.singletonMap( ATTR_EMPLOYEE_NUMBER, ATTR_EMPLOYEE_NUMBER_VALUE ) );
        assertNotPassed( bean );
    }

    @Test
    public void testAttributeNotOnFormIsIgnored() throws Exception
    {
        final ChangePasswordBean bean = processForm( employeeNumberForm(), Collections.singletonMap( ATTR_DEPARTMENT, ATTR_DEPARTMENT_VALUE ) );
        assertIgnored( bean );
    }

    @Test
    public void testEmptyAttributeValueIsNotPassed() throws Exception
    {
        final ChangePasswordBean bean = processForm( employeeNumberForm(), Collections.singletonMap( ATTR_EMPLOYEE_NUMBER, "" ) );
        assertNotPassed( bean );
    }

    @Test
    public void testIncorrectAttributeIsNotPassed() throws Exception
    {
        final ChangePasswordBean bean = processForm( employeeNumberForm(), Collections.singletonMap( ATTR_EMPLOYEE_NUMBER, "999999" ) );
        assertNotPassed( bean );
    }

    @Test
    public void testCorrectThenIncorrectAttributeIsNotPassed() throws Exception
    {
        final Map<String, String> requestParams = new HashMap<>();
        requestParams.put( ATTR_EMPLOYEE_NUMBER, ATTR_EMPLOYEE_NUMBER_VALUE );
        requestParams.put( ATTR_DEPARTMENT, "99" );
        final ChangePasswordBean bean = processForm( employeeNumberAndDepartmentForm(), requestParams );
        assertNotPassed( bean );
    }

    @Test
    public void testOmittedRequiredAttributeIsIgnored() throws Exception
    {
        final ChangePasswordBean bean = processForm(
                Collections.singletonList( formItem( ATTR_EMPLOYEE_NUMBER, true ) ),
                Collections.emptyMap() );
        assertIgnored( bean );
    }

    @Test
    public void testCorrectAttributesArePassed() throws Exception
    {
        final ChangePasswordBean bean = processForm( employeeNumberAndDepartmentForm(), LDAP_VALUES );
        Assert.assertTrue( "correct attribute values must pass the require form", bean.isFormPassed() );
        Assert.assertEquals( 0, pwmApplication.intruderManager.userIdentityMarks );
    }

    @Test
    public void testEmptyRequireFormIsPassed() throws Exception
    {
        final ChangePasswordBean bean = processForm( Collections.emptyList(), Collections.emptyMap() );
        Assert.assertTrue( "an empty require form must pass", bean.isFormPassed() );
        Assert.assertEquals( 0, pwmApplication.intruderManager.userIdentityMarks );
    }

    @Test
    public void testMissingValueErrorShowsFormLabel() throws Exception
    {
        assertErrorShowsFormLabel( Collections.emptyMap() );
    }

    @Test
    public void testIncorrectValueErrorShowsFormLabel() throws Exception
    {
        assertErrorShowsFormLabel( Collections.singletonMap( labeledEmployeeNumberItem(), "999999" ) );
    }

    private void assertErrorShowsFormLabel( final Map<FormConfiguration, String> formValues ) throws Exception
    {
        final PwmRequest pwmRequest = Mockito.mock( PwmRequest.class );
        Mockito.when( pwmRequest.getLocale() ).thenReturn( Locale.ENGLISH );
        Mockito.when( pwmRequest.getLabel() ).thenReturn( SESSION_LABEL );

        final PwmDataValidationException e = Assert.assertThrows( PwmDataValidationException.class,
                () -> ChangePasswordServletUtil.validateParamsAgainstLDAP(
                        Collections.singletonList( labeledEmployeeNumberItem() ), formValues, pwmRequest, makeChaiUser() ) );

        Assert.assertArrayEquals( new String[] {EMPLOYEE_NUMBER_LABEL}, e.getErrorInformation().getFieldValues() );
    }

    private static FormConfiguration labeledEmployeeNumberItem()
    {
        return FormConfiguration.builder()
                .name( ATTR_EMPLOYEE_NUMBER )
                .type( FormConfiguration.Type.text )
                .labels( Collections.singletonMap( "", EMPLOYEE_NUMBER_LABEL ) )
                .build();
    }

    private void assertNotPassed( final ChangePasswordBean bean )
    {
        Assert.assertFalse( "require form must not pass without a correct value for every attribute", bean.isFormPassed() );
        Assert.assertEquals( "failed require form must be marked as an intruder attempt against the user",
                1, pwmApplication.intruderManager.userIdentityMarks );
    }

    private void assertIgnored( final ChangePasswordBean bean )
    {
        Assert.assertFalse( "require form must not pass without any attribute values", bean.isFormPassed() );
        Assert.assertEquals( 0, pwmApplication.intruderManager.userIdentityMarks );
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

    private static List<FormConfiguration> employeeNumberForm()
    {
        // required=false matches rows created by the config editor for password.require.form
        return Collections.singletonList( formItem( ATTR_EMPLOYEE_NUMBER, false ) );
    }

    private static List<FormConfiguration> employeeNumberAndDepartmentForm()
    {
        return Arrays.asList( formItem( ATTR_EMPLOYEE_NUMBER, false ), formItem( ATTR_DEPARTMENT, false ) );
    }

    private static ChangePasswordProfile makeChangePasswordProfile( final List<FormConfiguration> requireForm )
            throws Exception
    {
        final StoredConfigurationModifier modifier = StoredConfigurationModifier.newModifier( StoredConfigurationFactory.newConfig() );
        modifier.writeSetting( PwmSetting.PASSWORD_REQUIRE_FORM, "default", new FormValue( requireForm ), null );
        return new Configuration( modifier.newStoredConfiguration() ).getChangePasswordProfile().get( "default" );
    }

    private ChangePasswordBean processForm( final List<FormConfiguration> requireForm, final Map<String, String> requestParams )
            throws Exception
    {
        final ChangePasswordBean bean = new ChangePasswordBean();
        pwmApplication.changePasswordBean = bean;

        final LocalSessionStateBean sessionStateBean = new LocalSessionStateBean();
        sessionStateBean.setLocale( Locale.ENGLISH );

        // the session's ldap actor and change password profile come from an authenticated session, so they are mocked
        final SessionManager sessionManager = Mockito.mock( SessionManager.class );
        Mockito.when( sessionManager.getActor() ).thenReturn( makeChaiUser() );
        Mockito.when( sessionManager.getChangePasswordProfile() ).thenReturn( makeChangePasswordProfile( requireForm ) );

        final PwmSession pwmSession = Mockito.mock( PwmSession.class );
        Mockito.when( pwmSession.getSessionManager() ).thenReturn( sessionManager );
        Mockito.when( pwmSession.getSessionStateBean() ).thenReturn( sessionStateBean );
        Mockito.when( pwmSession.getLoginInfoBean() ).thenReturn( new LoginInfoBean() );
        Mockito.when( pwmSession.getUserInfo() ).thenReturn( UserInfoBean.builder().userIdentity( USER_IDENTITY ).build() );

        final PwmRequest pwmRequest = Mockito.mock( PwmRequest.class );
        Mockito.when( pwmRequest.getPwmApplication() ).thenReturn( pwmApplication );
        Mockito.when( pwmRequest.getPwmSession() ).thenReturn( pwmSession );
        Mockito.when( pwmRequest.getConfig() ).thenReturn( pwmApplication.getConfig() );
        Mockito.when( pwmRequest.getLabel() ).thenReturn( SESSION_LABEL );
        Mockito.when( pwmRequest.getLocale() ).thenReturn( Locale.ENGLISH );
        Mockito.when( pwmRequest.readParametersAsMap() ).thenReturn( new HashMap<>( requestParams ) );

        new PrivateChangePasswordServlet().processFormAction( pwmRequest );
        return bean;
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

    // holds the session's change password bean and records intruder attempts; services that do not start for an
    // internal runtime instance are replaced here
    private static class TestPwmApplication extends PwmApplication
    {
        private ChangePasswordBean changePasswordBean;

        private final TestIntruderManager intruderManager = new TestIntruderManager();

        private final SessionStateService sessionStateService = new SessionStateService()
        {
            @Override
            public <E extends PwmSessionBean> E getBean( final PwmRequest pwmRequest, final Class<E> theClass )
            {
                return theClass.cast( changePasswordBean );
            }
        };

        TestPwmApplication( final PwmEnvironment pwmEnvironment ) throws PwmUnrecoverableException
        {
            super( pwmEnvironment );
        }

        @Override
        public SessionStateService getSessionStateService()
        {
            // called during super construction before this subclass's fields are initialized
            return sessionStateService == null ? super.getSessionStateService() : sessionStateService;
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
            public void markAddressAndSession( final PwmRequest pwmRequest )
            {
            }
        }
    }
}
