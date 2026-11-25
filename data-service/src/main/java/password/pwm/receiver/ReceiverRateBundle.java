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

import password.pwm.util.EventRateMeter;
import password.pwm.util.java.TimeDuration;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Collections;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Tracks a moving average events-per-second rate for each value of an enum.
 */
public class ReceiverRateBundle<K extends Enum<K>>
{
    private static final TimeDuration DEFAULT_PERIOD = TimeDuration.MINUTE;

    private final Class<K> keyType;
    private final Map<K, EventRateMeter> statMap;

    public ReceiverRateBundle( final Class<K> keyType )
    {
        this.keyType = keyType;
        this.statMap = new EnumMap<>( keyType );
        for ( final K key : keyType.getEnumConstants() )
        {
            statMap.put( key, new EventRateMeter( DEFAULT_PERIOD ) );
        }
    }

    public void markEvent( final K stat )
    {
        statMap.get( stat ).markEvents( 1 );
    }

    public Map<String, String> debugStats()
    {
        final Map<String, String> returnMap = new LinkedHashMap<>();
        for ( final K key : keyType.getEnumConstants() )
        {
            final BigDecimal eps = statMap.get( key ).readEventRate();
            returnMap.put( key.name(), eps.setScale( 3, RoundingMode.HALF_UP ).toPlainString() );
        }
        return Collections.unmodifiableMap( returnMap );
    }
}
