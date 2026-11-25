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

import password.pwm.util.java.AtomicLoopLongIncrementer;
import password.pwm.util.java.StringUtil;
import password.pwm.util.java.TimeDuration;

import javax.servlet.Filter;
import javax.servlet.FilterChain;
import javax.servlet.ServletException;
import javax.servlet.ServletRequest;
import javax.servlet.ServletResponse;
import javax.servlet.annotation.WebFilter;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Instant;
import java.util.List;

@WebFilter( filterName = "RequestLoggerFilter", urlPatterns = "/*" )
public class RequestLoggerFilter implements Filter
{
    private static final Logger LOGGER = Logger.createLogger( RequestLoggerFilter.class );
    private static final AtomicLoopLongIncrementer REQ_COUNTER = new AtomicLoopLongIncrementer();

    @Override
    public void doFilter( final ServletRequest request, final ServletResponse response, final FilterChain chain )
            throws ServletException, IOException
    {
        final Instant startTime = Instant.now();
        try
        {
            chain.doFilter( request, response );
        }
        finally
        {
            if ( request instanceof HttpServletRequest && response instanceof HttpServletResponse )
            {
                final HttpServletRequest req = ( HttpServletRequest ) request;
                final HttpServletResponse resp = ( HttpServletResponse ) response;
                final long requestId = REQ_COUNTER.next();
                final TimeDuration timeDuration = TimeDuration.fromCurrent( startTime );
                LOGGER.debug( "http request #" + requestId
                        + " " + TelemetryValidator.forLog( req.getMethod() ) + " " + TelemetryValidator.forLog( req.getRequestURI() )
                        + " status=" + resp.getStatus()
                        + " from " + TelemetryValidator.forLog( srcAddress( req ) )
                        + " (" + timeDuration.asCompactString() + ")" );
            }
        }
    }

    /**
     * Client address, preferring the first X-Forwarded-For value since the service runs behind a proxy.
     * Reverse DNS lookups are intentionally not performed, they would block each request.
     */
    static String srcAddress( final HttpServletRequest request )
    {
        final String xForwardedForValue = request.getHeader( "X-Forwarded-For" );
        if ( StringUtil.isEmpty( xForwardedForValue ) )
        {
            return request.getRemoteAddr();
        }

        final List<String> values = StringUtil.splitAndTrim( xForwardedForValue, "," );
        return values.isEmpty() ? request.getRemoteAddr() : values.get( 0 );
    }
}
