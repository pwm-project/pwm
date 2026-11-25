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

import password.pwm.PwmAboutProperty;
import password.pwm.bean.TelemetryPublishBean;
import password.pwm.config.PwmSetting;
import password.pwm.svc.stats.Statistic;
import password.pwm.util.java.JavaHelper;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Pattern;

/**
 * Validates and sanitizes telemetry submitted by anonymous clients before it is stored.
 */
final class TelemetryValidator
{
    static final int MAX_BODY_CHARS = 256 * 1024;

    private static final Pattern INSTANCE_HASH_PATTERN = Pattern.compile( "^[0-9A-Fa-f]{32,128}$" );
    private static final Duration MAX_CLOCK_SKEW = Duration.ofMinutes( 10 );

    private static final int MAX_ID_LENGTH = 128;
    private static final int MAX_DESCRIPTION_LENGTH = 256;
    private static final int MAX_SHORT_VALUE_LENGTH = 128;
    private static final int MAX_ABOUT_VALUE_LENGTH = 1024;
    private static final int MAX_COLLECTION_SIZE = 500;
    private static final int MAX_LOG_VALUE_LENGTH = 256;

    private TelemetryValidator()
    {
    }

    static class InvalidTelemetryException extends Exception
    {
        private static final long serialVersionUID = 1L;

        InvalidTelemetryException( final String reason )
        {
            super( reason );
        }
    }

    /**
     * Returns a sanitized copy of the bean, with the timestamp replaced by the server receive time.
     *
     * @throws InvalidTelemetryException if the bean is not acceptable; the message is for server logs only.
     */
    static TelemetryPublishBean validate( final TelemetryPublishBean input, final Instant receiveTime )
            throws InvalidTelemetryException
    {
        if ( input == null )
        {
            throw new InvalidTelemetryException( "empty telemetry body" );
        }

        final String instanceHash = input.getInstanceHash();
        if ( instanceHash == null || !INSTANCE_HASH_PATTERN.matcher( instanceHash ).matches() )
        {
            throw new InvalidTelemetryException( "missing or malformed instanceHash" );
        }

        if ( input.getAbout() == null )
        {
            throw new InvalidTelemetryException( "missing about data" );
        }

        checkSize( "about", input.getAbout().size() );
        checkSize( "statistics", input.getStatistics() == null ? 0 : input.getStatistics().size() );
        checkSize( "configuredSettings", input.getConfiguredSettings() == null ? 0 : input.getConfiguredSettings().size() );

        return TelemetryPublishBean.builder()
                .timestamp( receiveTime )
                .id( clean( input.getId(), MAX_ID_LENGTH ) )
                .instanceHash( instanceHash )
                .siteDescription( clean( input.getSiteDescription(), MAX_DESCRIPTION_LENGTH ) )
                .installTime( cleanInstallTime( input.getInstallTime(), receiveTime ) )
                .ldapVendorName( clean( input.getLdapVendorName(), MAX_SHORT_VALUE_LENGTH ) )
                .statistics( cleanStatistics( input.getStatistics() ) )
                .configuredSettings( cleanSettings( input.getConfiguredSettings() ) )
                .versionBuild( clean( input.getVersionBuild(), MAX_SHORT_VALUE_LENGTH ) )
                .versionVersion( clean( input.getVersionVersion(), MAX_SHORT_VALUE_LENGTH ) )
                .about( cleanAbout( input.getAbout() ) )
                .build();
    }

    /**
     * Make an untrusted value safe to write to a single log line.
     */
    static String forLog( final String value )
    {
        final String cleaned = clean( value, MAX_LOG_VALUE_LENGTH );
        return cleaned == null ? "" : cleaned;
    }

    private static void checkSize( final String name, final int size )
            throws InvalidTelemetryException
    {
        if ( size > MAX_COLLECTION_SIZE )
        {
            throw new InvalidTelemetryException( name + " has too many entries: " + size );
        }
    }

    /**
     * Strips control and bidirectional-override characters, trims, and truncates to maxLength.
     */
    static String clean( final String input, final int maxLength )
    {
        if ( input == null )
        {
            return null;
        }

        final StringBuilder sb = new StringBuilder( Math.min( input.length(), maxLength ) );
        for ( int i = 0; i < input.length() && sb.length() < maxLength; i++ )
        {
            final char c = input.charAt( i );
            if ( !Character.isISOControl( c ) && !isBidiControl( c ) )
            {
                sb.append( c );
            }
        }

        // don't leave half of a surrogate pair at the truncation point
        if ( sb.length() > 0 && Character.isHighSurrogate( sb.charAt( sb.length() - 1 ) ) )
        {
            sb.setLength( sb.length() - 1 );
        }

        return sb.toString().trim();
    }

    private static boolean isBidiControl( final char c )
    {
        return ( c >= '‪' && c <= '‮' ) || ( c >= '⁦' && c <= '⁩' ) || c == '‎' || c == '‏';
    }

    private static Instant cleanInstallTime( final Instant installTime, final Instant receiveTime )
    {
        if ( installTime == null || installTime.isAfter( receiveTime.plus( MAX_CLOCK_SKEW ) ) )
        {
            return null;
        }
        return installTime;
    }

    private static Map<String, String> cleanAbout( final Map<String, String> about )
    {
        final Map<String, String> returnMap = new TreeMap<>();
        for ( final Map.Entry<String, String> entry : about.entrySet() )
        {
            final String key = entry.getKey();
            if ( key != null && entry.getValue() != null
                    && JavaHelper.readEnumFromString( PwmAboutProperty.class, key ).isPresent() )
            {
                returnMap.put( key, clean( entry.getValue(), MAX_ABOUT_VALUE_LENGTH ) );
            }
        }
        return Collections.unmodifiableMap( returnMap );
    }

    private static Map<String, String> cleanStatistics( final Map<String, String> statistics )
            throws InvalidTelemetryException
    {
        final Map<String, String> returnMap = new TreeMap<>();
        if ( statistics == null )
        {
            return Collections.unmodifiableMap( returnMap );
        }

        for ( final Map.Entry<String, String> entry : statistics.entrySet() )
        {
            final String key = entry.getKey();
            if ( key != null && Statistic.forKey( key ).isPresent() )
            {
                final long value = parseCount( entry.getValue() );
                returnMap.put( key, Long.toString( value ) );
            }
        }
        return Collections.unmodifiableMap( returnMap );
    }

    private static long parseCount( final String value )
            throws InvalidTelemetryException
    {
        try
        {
            final long parsed = Long.parseLong( value == null ? "" : value.trim() );
            if ( parsed < 0 )
            {
                throw new InvalidTelemetryException( "negative statistic value" );
            }
            return parsed;
        }
        catch ( final NumberFormatException e )
        {
            throw new InvalidTelemetryException( "non-numeric statistic value" );
        }
    }

    private static List<String> cleanSettings( final List<String> settings )
    {
        final Set<String> returnSet = new LinkedHashSet<>();
        if ( settings != null )
        {
            for ( final String key : settings )
            {
                if ( key != null && PwmSetting.forKey( key ).isPresent() )
                {
                    returnSet.add( key );
                }
            }
        }
        return Collections.unmodifiableList( new ArrayList<>( returnSet ) );
    }
}
