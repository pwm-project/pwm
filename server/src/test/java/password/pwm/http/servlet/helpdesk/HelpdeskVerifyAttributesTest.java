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

package password.pwm.http.servlet.helpdesk;

import com.novell.ldapchai.ChaiUser;
import org.junit.Assert;
import org.junit.Test;
import org.mockito.Mockito;
import password.pwm.bean.SessionLabel;
import password.pwm.config.value.data.FormConfiguration;
import password.pwm.http.PwmRequest;

import java.lang.reflect.Proxy;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Helpdesk attribute verification must fail, not error, when a verification value is missing.
 */
public class HelpdeskVerifyAttributesTest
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

    private static final SessionLabel SESSION_LABEL = SessionLabel.builder().sessionID( "test" ).build();

    @Test
    public void testCorrectAttributesAreVerified()
    {
        Assert.assertTrue( verify( LDAP_VALUES ) );
    }

    @Test
    public void testOmittedAttributeIsNotVerified()
    {
        Assert.assertFalse( verify( Collections.singletonMap( ATTR_EMPLOYEE_NUMBER, ATTR_EMPLOYEE_NUMBER_VALUE ) ) );
    }

    @Test
    public void testNoAttributesIsNotVerified()
    {
        Assert.assertFalse( verify( Collections.emptyMap() ) );
    }

    @Test
    public void testEmptyAttributeValueIsNotVerified()
    {
        final Map<String, String> bodyMap = new HashMap<>( LDAP_VALUES );
        bodyMap.put( ATTR_DEPARTMENT, "" );
        Assert.assertFalse( verify( bodyMap ) );
    }

    @Test
    public void testIncorrectAttributeIsNotVerified()
    {
        final Map<String, String> bodyMap = new HashMap<>( LDAP_VALUES );
        bodyMap.put( ATTR_DEPARTMENT, "99" );
        Assert.assertFalse( verify( bodyMap ) );
    }

    private static boolean verify( final Map<String, String> bodyMap )
    {
        final PwmRequest pwmRequest = Mockito.mock( PwmRequest.class );
        Mockito.when( pwmRequest.getLabel() ).thenReturn( SESSION_LABEL );

        final List<FormConfiguration> verificationForm = Arrays.asList( formItem( ATTR_EMPLOYEE_NUMBER ), formItem( ATTR_DEPARTMENT ) );
        return HelpdeskServletUtil.verifyAttributes( pwmRequest, verificationForm, bodyMap, makeChaiUser() );
    }

    private static FormConfiguration formItem( final String name )
    {
        return FormConfiguration.builder()
                .name( name )
                .type( FormConfiguration.Type.text )
                .labels( Collections.singletonMap( "", name ) )
                .build();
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
                            // ldapchai rejects a null compare value the same way
                            if ( args[1] == null )
                            {
                                throw new NullPointerException( "value must not be null" );
                            }
                            return args[1].equals( LDAP_VALUES.get( ( String ) args[0] ) );

                        case "toString":
                            return "test ChaiUser";

                        case "hashCode":
                            return System.identityHashCode( proxy );

                        case "equals":
                            return proxy == args[0];

                        default:
                            throw new UnsupportedOperationException( "test ChaiUser does not support " + method.getName() );
                    }
                } );
    }
}
