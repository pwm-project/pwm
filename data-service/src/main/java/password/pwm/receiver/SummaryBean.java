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

package password.pwm.receiver;

import lombok.Builder;
import lombok.Value;
import password.pwm.PwmAboutProperty;
import password.pwm.bean.TelemetryPublishBean;
import password.pwm.config.PwmSetting;
import password.pwm.svc.stats.Statistic;
import password.pwm.util.java.TimeDuration;

import java.time.Duration;
import java.time.Instant;
import java.util.Iterator;
import java.util.Map;
import java.util.TreeMap;

@Value
@Builder
public class SummaryBean
{
    private int serverCount;
    private Map<String, SiteSummary> siteSummary;
    private Map<String, Long> ldapVendorCount;
    private Map<String, Long> appServerCount;
    private Map<String, Long> settingCount;
    private Map<String, Long> statCount;
    private Map<String, Long> osCount;
    private Map<String, Long> dbCount;
    private Map<String, Long> javaCount;
    private Map<String, Long> appVersionCount;
    private Map<String, Long> deploymentCount;

    static SummaryBean fromStorage( final Storage storage, final TimeDuration maxAge )
    {

        final String naText = "n/a";

        int serverCount = 0;
        final Map<String, SiteSummary> siteSummaryMap = new TreeMap<>();
        final Map<String, Long> ldapVendorCount = new TreeMap<>();
        final Map<String, Long> appServerCount = new TreeMap<>();
        final Map<String, Long> settingCount = new TreeMap<>();
        final Map<String, Long> statCount = new TreeMap<>();
        final Map<String, Long> osCount = new TreeMap<>();
        final Map<String, Long> dbCount = new TreeMap<>();
        final Map<String, Long> javaCount = new TreeMap<>();
        final Map<String, Long> appVersionCount = new TreeMap<>();
        final Map<String, Long> deploymentCount = new TreeMap<>();

        final Instant now = Instant.now();
        for ( Iterator<TelemetryPublishBean> iterator = storage.iterator(); iterator.hasNext(); )
        {
            final TelemetryPublishBean bean = iterator.next();

            // skip records that can't be summarized, so one bad record can't break the viewer
            if ( bean == null || bean.getAbout() == null || bean.getTimestamp() == null || bean.getTimestamp().isAfter( now ) )
            {
                continue;
            }

            final TimeDuration age = TimeDuration.fromCurrent( bean.getTimestamp() );

            if ( age.isShorterThan( maxAge ) )
            {
                serverCount++;
                final String hashID = bean.getInstanceHash();
                final String ldapVendor = bean.getLdapVendorName() == null
                        ? naText
                        : bean.getLdapVendorName();

                final String dbVendor = dbVendorName( bean );

                final String deploymentType = bean.getAbout().getOrDefault( PwmAboutProperty.app_deployment_type.name(), naText );

                final SiteSummary siteSummary = SiteSummary.builder()
                        .description( bean.getSiteDescription() )
                        .version( bean.getVersionVersion() )
                        .installAge( bean.getInstallTime() == null ? null : TimeDuration.fromCurrent( bean.getInstallTime() ).asDuration() )
                        .updateAge( TimeDuration.fromCurrent( bean.getTimestamp() ).asDuration() )
                        .ldapVendor( ldapVendor )
                        .osName( bean.getAbout().get( PwmAboutProperty.java_osName.name() ) )
                        .osVersion( bean.getAbout().get( PwmAboutProperty.java_osVersion.name() ) )
                        .servletName( bean.getAbout().get( PwmAboutProperty.java_appServerInfo.name() ) )
                        .dbVendor( dbVendor )
                        .javaVm( javaVmInfo( bean, "n/a" ) )
                        .deploymentType( deploymentType )
                        .build();

                siteSummaryMap.put( hashID, siteSummary );

                incrementCounterMap( dbCount, dbVendor );

                incrementCounterMap( ldapVendorCount, ldapVendor );

                incrementCounterMap( appServerCount, siteSummary.getServletName() );

                incrementCounterMap( osCount, bean.getAbout().get( PwmAboutProperty.java_osName.name() ) );

                incrementCounterMap( javaCount, siteSummary.getJavaVm() );

                incrementCounterMap( appVersionCount, siteSummary.getVersion() );

                incrementCounterMap( deploymentCount, deploymentType );

                if ( bean.getConfiguredSettings() != null )
                {
                    for ( final String settingKey : bean.getConfiguredSettings() )
                    {
                        PwmSetting.forKey( settingKey ).ifPresent( ( setting ) ->
                        {
                            final String description = setting.toMenuLocationDebug( null, null );
                            incrementCounterMap( settingCount, description );
                        } );
                    }
                }

                if ( bean.getStatistics() != null )
                {
                    for ( final Map.Entry<String, String> statEntry : bean.getStatistics().entrySet() )
                    {
                        final long count = parseCount( statEntry.getValue() );
                        Statistic.forKey( statEntry.getKey() ).ifPresent( ( statistic ->
                                incrementCounterMap( statCount, statistic.getLabel( null ), count ) ) );
                    }
                }
            }
        }


        return SummaryBean.builder()
                .serverCount( serverCount )
                .siteSummary( siteSummaryMap )
                .ldapVendorCount( ldapVendorCount )
                .settingCount( settingCount )
                .statCount( statCount )
                .appServerCount( appServerCount )
                .osCount( osCount )
                .dbCount( dbCount )
                .javaCount( javaCount )
                .appVersionCount( appVersionCount )
                .deploymentCount( deploymentCount )
                .build();

    }

    private static void incrementCounterMap( final Map<String, Long> map, final String key )
    {
        incrementCounterMap( map, key, 1 );
    }

    private static void incrementCounterMap( final Map<String, Long> map, final String key, final long count )
    {
        if ( map == null || key == null || count < 0 )
        {
            return;
        }

        // saturate instead of overflowing
        map.merge( key, count, ( a, b ) -> a > Long.MAX_VALUE - b ? Long.MAX_VALUE : a + b );
    }

    private static long parseCount( final String value )
    {
        try
        {
            return value == null ? 0 : Math.max( 0, Long.parseLong( value.trim() ) );
        }
        catch ( final NumberFormatException e )
        {
            return 0;
        }
    }

    private static String dbVendorName( final TelemetryPublishBean bean )
    {
        String dbVendor = "n/a";
        final Map<String, String> aboutMap = bean.getAbout();
        if ( aboutMap.get( PwmAboutProperty.database_databaseProductName.name() ) != null )
        {
            dbVendor = aboutMap.get( PwmAboutProperty.database_databaseProductName.name() );

            if ( aboutMap.get( PwmAboutProperty.database_databaseProductVersion.name() ) != null )
            {
                dbVendor += "/" + aboutMap.get( PwmAboutProperty.database_databaseProductVersion.name() );
            }
        }
        return dbVendor;
    }

    private static String javaVmInfo( final TelemetryPublishBean bean, final String naText )
    {
        return bean.getAbout().getOrDefault( PwmAboutProperty.java_vmName.name(), naText )
                + " ("
                + bean.getAbout().getOrDefault( PwmAboutProperty.java_vmVendor.name(), naText )
                + " ) "
                + bean.getAbout().getOrDefault( PwmAboutProperty.java_vmVersion.name(), naText );
    }

    @Value
    @Builder
    public static class SiteSummary
    {
        private String description;
        private String version;
        private Duration installAge;
        private Duration updateAge;
        private String ldapVendor;
        private String osName;
        private String osVersion;
        private String servletName;
        private String dbVendor;
        private String javaVm;
        private String deploymentType;
    }
}
