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

import password.pwm.bean.TelemetryPublishBean;
import password.pwm.error.ErrorInformation;
import password.pwm.error.PwmError;
import password.pwm.http.PwmHttpRequestWrapper;
import password.pwm.i18n.Message;
import password.pwm.util.java.JsonUtil;
import password.pwm.ws.server.RestResultBean;

import javax.servlet.annotation.WebServlet;
import javax.servlet.http.HttpServlet;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.time.Instant;

@WebServlet(
        name = "TelemetryRestReceiver",
        urlPatterns = {
                "/telemetry",
        }
)
public class TelemetryRestReceiver extends HttpServlet
{
    private static final Logger LOGGER = Logger.createLogger( TelemetryRestReceiver.class );

    /** UTF-8 uses at most 4 bytes per char, used to reject an oversize Content-Length before reading. */
    private static final long MAX_BODY_BYTES = TelemetryValidator.MAX_BODY_CHARS * 4L;

    private static class BodyTooLargeException extends Exception
    {
        private static final long serialVersionUID = 1L;
    }

    @Override
    protected void doPost( final HttpServletRequest req, final HttpServletResponse resp )
            throws IOException
    {
        final boolean jsonPrettyPrint = PwmHttpRequestWrapper.isPrettyPrintJsonParameterTrue( req );
        resp.setContentType( "application/json;charset=UTF-8" );
        final String source = TelemetryValidator.forLog( RequestLoggerFilter.srcAddress( req ) );

        try
        {
            final PwmReceiverApp app = ContextManager.getContextManager( this.getServletContext() ).getApp();
            app.markRequest( PwmReceiverApp.StatKey.TelemetryPublishRequests );

            final Storage storage = app.getStorage();
            if ( storage == null )
            {
                LOGGER.info( "telemetry rejected from " + source + ": storage is not available" );
                sendError( resp, HttpServletResponse.SC_SERVICE_UNAVAILABLE, PwmError.ERROR_SERVICE_NOT_AVAILABLE, jsonPrettyPrint );
                return;
            }

            final String input = readBoundedBody( req );
            final TelemetryPublishBean submitted = parseJson( input );
            final TelemetryPublishBean telemetryPublishBean = TelemetryValidator.validate( submitted, Instant.now() );

            final Storage.StoreResult storeResult = storage.store( telemetryPublishBean );
            if ( storeResult == Storage.StoreResult.REJECTED_FULL )
            {
                LOGGER.info( "telemetry rejected from " + source + ": storage record limit reached" );
                sendError( resp, HttpServletResponse.SC_SERVICE_UNAVAILABLE, PwmError.ERROR_SERVICE_NOT_AVAILABLE, jsonPrettyPrint );
                return;
            }

            LOGGER.debug( "telemetry " + storeResult + " for site '" + telemetryPublishBean.getSiteDescription() + "' from " + source );
            resp.getWriter().print( RestResultBean.forSuccessMessage( null, null, null, Message.Success_Unknown ).toJson( jsonPrettyPrint ) );
        }
        catch ( final BodyTooLargeException e )
        {
            LOGGER.info( "telemetry rejected from " + source + ": request body too large" );
            sendError( resp, HttpServletResponse.SC_REQUEST_ENTITY_TOO_LARGE, PwmError.ERROR_FIELD_TOO_LONG, jsonPrettyPrint );
        }
        catch ( final TelemetryValidator.InvalidTelemetryException e )
        {
            LOGGER.info( "telemetry rejected from " + source + ": " + TelemetryValidator.forLog( e.getMessage() ) );
            sendError( resp, HttpServletResponse.SC_BAD_REQUEST, PwmError.ERROR_FIELD_REQUIRED, jsonPrettyPrint );
        }
        catch ( final RuntimeException e )
        {
            // detail is logged, never returned to the client
            LOGGER.info( "telemetry processing error for request from " + source + ": "
                    + TelemetryValidator.forLog( e.getClass().getSimpleName() + " " + e.getMessage() ) );
            sendError( resp, HttpServletResponse.SC_INTERNAL_SERVER_ERROR, PwmError.ERROR_INTERNAL, jsonPrettyPrint );
        }
    }

    private static TelemetryPublishBean parseJson( final String input )
            throws TelemetryValidator.InvalidTelemetryException
    {
        try
        {
            return JsonUtil.deserialize( input, TelemetryPublishBean.class );
        }
        catch ( final RuntimeException e )
        {
            throw new TelemetryValidator.InvalidTelemetryException( "unparseable json: " + e.getClass().getSimpleName() );
        }
    }

    /**
     * Reads at most {@link TelemetryValidator#MAX_BODY_CHARS} characters, stopping as soon as the limit is
     * exceeded so an oversize request is never buffered in memory.
     */
    private static String readBoundedBody( final HttpServletRequest req )
            throws IOException, BodyTooLargeException
    {
        if ( req.getContentLengthLong() > MAX_BODY_BYTES )
        {
            throw new BodyTooLargeException();
        }

        final StringBuilder sb = new StringBuilder();
        final char[] buffer = new char[8192];
        try ( Reader reader = new InputStreamReader( req.getInputStream(), StandardCharsets.UTF_8 ) )
        {
            int read;
            while ( ( read = reader.read( buffer ) ) != -1 )
            {
                sb.append( buffer, 0, read );
                if ( sb.length() > TelemetryValidator.MAX_BODY_CHARS )
                {
                    throw new BodyTooLargeException();
                }
            }
        }
        return sb.toString();
    }

    private static void sendError(
            final HttpServletResponse resp,
            final int httpStatus,
            final PwmError pwmError,
            final boolean jsonPrettyPrint
    )
            throws IOException
    {
        resp.setStatus( httpStatus );
        final RestResultBean restResultBean = RestResultBean.fromError( new ErrorInformation( pwmError ) );
        resp.getWriter().print( restResultBean.toJson( jsonPrettyPrint ) );
    }
}
