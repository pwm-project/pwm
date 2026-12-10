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

package password.pwm.util.form;

import org.junit.Assert;
import org.junit.Test;
import password.pwm.config.value.data.FormConfiguration;

import java.util.Collections;
import java.util.Locale;
import java.util.Map;

public class FormUtilityReadFormValuesTest
{
    private static final String ATTR_OPT_IN = "optIn";
    private static final String ATTR_TITLE = "title";

    @Test
    public void testReadOnlyCheckboxIsIgnored() throws Exception
    {
        final FormConfiguration formItem = formItem( ATTR_OPT_IN, FormConfiguration.Type.checkbox, true );
        final Map<FormConfiguration, String> formValues = FormUtility.readFormValuesFromMap(
                Collections.singletonMap( ATTR_OPT_IN, "TRUE" ), Collections.singletonList( formItem ), Locale.ENGLISH );

        Assert.assertFalse( "a read only checkbox must not take a submitted value", formValues.containsKey( formItem ) );
    }

    @Test
    public void testReadOnlyTextIsIgnored() throws Exception
    {
        final FormConfiguration formItem = formItem( ATTR_TITLE, FormConfiguration.Type.text, true );
        final Map<FormConfiguration, String> formValues = FormUtility.readFormValuesFromMap(
                Collections.singletonMap( ATTR_TITLE, "Manager" ), Collections.singletonList( formItem ), Locale.ENGLISH );

        Assert.assertFalse( formValues.containsKey( formItem ) );
    }

    @Test
    public void testOmittedCheckboxIsUnchecked() throws Exception
    {
        // browsers do not submit unchecked checkboxes
        final FormConfiguration formItem = formItem( ATTR_OPT_IN, FormConfiguration.Type.checkbox, false );
        final Map<FormConfiguration, String> formValues = FormUtility.readFormValuesFromMap(
                Collections.emptyMap(), Collections.singletonList( formItem ), Locale.ENGLISH );

        Assert.assertEquals( "FALSE", formValues.get( formItem ) );
    }

    @Test
    public void testCheckedCheckboxIsChecked() throws Exception
    {
        final FormConfiguration formItem = formItem( ATTR_OPT_IN, FormConfiguration.Type.checkbox, false );
        final Map<FormConfiguration, String> formValues = FormUtility.readFormValuesFromMap(
                Collections.singletonMap( ATTR_OPT_IN, "on" ), Collections.singletonList( formItem ), Locale.ENGLISH );

        Assert.assertEquals( "TRUE", formValues.get( formItem ) );
    }

    private static FormConfiguration formItem( final String name, final FormConfiguration.Type type, final boolean readonly )
    {
        return FormConfiguration.builder()
                .name( name )
                .type( type )
                .readonly( readonly )
                .labels( Collections.singletonMap( "", name ) )
                .build();
    }
}
