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

import password.pwm.bean.pub.PublishVersionBean;
import password.pwm.error.ErrorInformation;
import password.pwm.error.PwmError;
import password.pwm.http.PwmHttpRequestWrapper;
import password.pwm.ws.server.RestResultBean;

import javax.servlet.annotation.WebServlet;
import javax.servlet.http.HttpServlet;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Collections;

@WebServlet(
        name = "PublishVersionServlet",
        urlPatterns = {
                "/version",
        }
)
public class PublishVersionServlet extends HttpServlet
{
    private static final Logger LOGGER = Logger.createLogger( PublishVersionServlet.class );

    @Override
    protected void doGet( final HttpServletRequest req, final HttpServletResponse resp )
            throws IOException
    {
        final boolean jsonPrettyPrint = PwmHttpRequestWrapper.isPrettyPrintJsonParameterTrue( req );
        resp.setContentType( "application/json;charset=UTF-8" );

        try
        {
            final PwmReceiverApp app = ContextManager.getContextManager( this.getServletContext() ).getApp();
            app.markRequest( PwmReceiverApp.StatKey.VersionCheckRequests );

            final PublishVersionBean publishVersionBean = new PublishVersionBean( Collections.singletonMap(
                    PublishVersionBean.VersionKey.current,
                    app.getSettings().getCurrentVersionInfo() ) );

            resp.getWriter().print( RestResultBean.withData( publishVersionBean ).toJson( jsonPrettyPrint ) );
        }
        catch ( final Exception e )
        {
            // detail is logged, never returned to the client
            LOGGER.info( "version check error: " + TelemetryValidator.forLog( e.getClass().getSimpleName() + " " + e.getMessage() ) );
            resp.setStatus( HttpServletResponse.SC_INTERNAL_SERVER_ERROR );
            final RestResultBean restResultBean = RestResultBean.fromError( new ErrorInformation( PwmError.ERROR_INTERNAL ) );
            resp.getWriter().print( restResultBean.toJson( jsonPrettyPrint ) );
        }
    }
}
