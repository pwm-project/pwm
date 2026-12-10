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

package password.pwm.http.servlet.updateprofile;

import org.junit.Assert;
import org.junit.Test;
import password.pwm.config.value.data.FormConfiguration;
import password.pwm.error.PwmError;
import password.pwm.error.PwmUnrecoverableException;
import password.pwm.http.bean.UpdateProfileBean;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public class UpdateProfileUtilTest
{
    private static final String ATTR_MAIL = "mail";
    private static final String ATTR_MOBILE = "mobile";
    private static final String ATTR_TITLE = "title";
    private static final String ATTR_OPT_IN = "optIn";
    private static final String ATTR_PHOTO = "jpegPhoto";

    @Test
    public void testVerifiedValueStaysVerified()
    {
        final UpdateProfileBean bean = new UpdateProfileBean();
        bean.getFormData().put( ATTR_MAIL, "alice@example.com" );
        UpdateProfileUtil.markTokenFieldVerified( bean, ATTR_MAIL );

        Assert.assertTrue( UpdateProfileUtil.remainingTokenValidations( Collections.singleton( ATTR_MAIL ), bean ).isEmpty() );
    }

    @Test
    public void testValueChangedAfterVerificationIsNotVerified()
    {
        final UpdateProfileBean bean = new UpdateProfileBean();
        bean.getFormData().put( ATTR_MAIL, "alice@example.com" );
        UpdateProfileUtil.markTokenFieldVerified( bean, ATTR_MAIL );

        bean.getFormData().put( ATTR_MAIL, "other@example.com" );

        Assert.assertEquals( "a value changed after verification must be verified again",
                Collections.singleton( ATTR_MAIL ),
                UpdateProfileUtil.remainingTokenValidations( Collections.singleton( ATTR_MAIL ), bean ) );
    }

    @Test
    public void testUnverifiedFieldRemains()
    {
        final UpdateProfileBean bean = new UpdateProfileBean();
        bean.getFormData().put( ATTR_MAIL, "alice@example.com" );
        bean.getFormData().put( ATTR_MOBILE, "5551234" );
        UpdateProfileUtil.markTokenFieldVerified( bean, ATTR_MAIL );

        final Set<String> required = new HashSet<>( Arrays.asList( ATTR_MAIL, ATTR_MOBILE ) );
        Assert.assertEquals( Collections.singleton( ATTR_MOBILE ), UpdateProfileUtil.remainingTokenValidations( required, bean ) );
    }

    @Test
    public void testFieldsNotSuppliedAreNotWritten() throws Exception
    {
        final Map<FormConfiguration, String> formMap = UpdateProfileUtil.formMapForUpdate(
                titleAndOptInForm(), Collections.singletonMap( ATTR_TITLE, "Manager" ), Locale.ENGLISH );

        Assert.assertEquals( "Manager", formMap.get( formItem( ATTR_TITLE, FormConfiguration.Type.text ) ) );
        Assert.assertFalse( "a checkbox that was not supplied must not be written",
                formMap.containsKey( formItem( ATTR_OPT_IN, FormConfiguration.Type.checkbox ) ) );
    }

    @Test
    public void testSuppliedCheckboxIsWritten() throws Exception
    {
        final Map<String, String> formValues = new HashMap<>();
        formValues.put( ATTR_TITLE, "Manager" );
        formValues.put( ATTR_OPT_IN, "FALSE" );

        final Map<FormConfiguration, String> formMap = UpdateProfileUtil.formMapForUpdate( titleAndOptInForm(), formValues, Locale.ENGLISH );

        Assert.assertEquals( "FALSE", formMap.get( formItem( ATTR_OPT_IN, FormConfiguration.Type.checkbox ) ) );
    }

    @Test
    public void testEditablePhotoFieldIsAccepted() throws Exception
    {
        Assert.assertEquals( ATTR_PHOTO, UpdateProfileUtil.photoFormConfiguration( photoForm( false ), ATTR_PHOTO, true ).getName() );
    }

    @Test
    public void testUnknownPhotoFieldIsRejected()
    {
        assertPhotoFieldRejected( photoForm( false ), "unknownField", true );
        assertPhotoFieldRejected( photoForm( false ), null, true );
    }

    @Test
    public void testNonPhotoFieldIsRejected()
    {
        assertPhotoFieldRejected( photoForm( false ), ATTR_MAIL, true );
        assertPhotoFieldRejected( photoForm( false ), ATTR_MAIL, false );
    }

    @Test
    public void testReadOnlyPhotoFieldIsReadableNotEditable() throws Exception
    {
        assertPhotoFieldRejected( photoForm( true ), ATTR_PHOTO, true );
        Assert.assertEquals( ATTR_PHOTO, UpdateProfileUtil.photoFormConfiguration( photoForm( true ), ATTR_PHOTO, false ).getName() );
    }

    private static void assertPhotoFieldRejected( final List<FormConfiguration> formFields, final String fieldName, final boolean requireEditable )
    {
        final PwmUnrecoverableException e = Assert.assertThrows( PwmUnrecoverableException.class,
                () -> UpdateProfileUtil.photoFormConfiguration( formFields, fieldName, requireEditable ) );
        Assert.assertEquals( PwmError.ERROR_MISSING_PARAMETER, e.getError() );
    }

    private static List<FormConfiguration> photoForm( final boolean photoReadOnly )
    {
        final FormConfiguration photo = FormConfiguration.builder()
                .name( ATTR_PHOTO )
                .type( FormConfiguration.Type.photo )
                .readonly( photoReadOnly )
                .labels( Collections.singletonMap( "", ATTR_PHOTO ) )
                .build();
        return Arrays.asList( formItem( ATTR_MAIL, FormConfiguration.Type.email ), photo );
    }

    private static List<FormConfiguration> titleAndOptInForm()
    {
        return Arrays.asList( formItem( ATTR_TITLE, FormConfiguration.Type.text ), formItem( ATTR_OPT_IN, FormConfiguration.Type.checkbox ) );
    }

    static FormConfiguration formItem( final String name, final FormConfiguration.Type type )
    {
        return FormConfiguration.builder()
                .name( name )
                .type( type )
                .labels( Collections.singletonMap( "", name ) )
                .build();
    }
}
