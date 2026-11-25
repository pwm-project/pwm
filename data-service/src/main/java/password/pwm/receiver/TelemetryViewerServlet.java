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

import password.pwm.util.java.StringUtil;
import password.pwm.util.java.TimeDuration;

import javax.servlet.ServletException;
import javax.servlet.annotation.WebServlet;
import javax.servlet.http.HttpServlet;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import java.io.IOException;

@WebServlet(
        name = "TelemetryViewer",
        urlPatterns = {
                "/viewer",
        }
)
public class TelemetryViewerServlet extends HttpServlet
{
    private static final String PARAM_DAYS = "days";
    private static final int DEFAULT_DAYS = 30;
    private static final int MAX_DAYS = 3650;

    public static final String SUMMARY_ATTR = "SummaryBean";

    @Override
    protected void doGet( final HttpServletRequest req, final HttpServletResponse resp ) throws ServletException, IOException
    {
        final int days = readDaysParam( req );
        final ContextManager contextManager = ContextManager.getContextManager( req.getServletContext() );
        final PwmReceiverApp app = contextManager.getApp();
        app.markRequest( PwmReceiverApp.StatKey.TelemetryViewRequests );

        {
            final String errorState = app.getStatus().getErrorState();
            if ( !StringUtil.isEmpty( errorState ) )
            {
                // the detailed error state is already logged at startup; don't expose it publicly
                resp.sendError( HttpServletResponse.SC_SERVICE_UNAVAILABLE, "service unavailable" );
                return;
            }
        }

        final Storage storage = app.getStorage();
        final SummaryBean summaryBean = SummaryBean.fromStorage( storage, TimeDuration.of( days, TimeDuration.Unit.DAYS ) );
        req.setAttribute( SUMMARY_ATTR, summaryBean );
        req.getServletContext().getRequestDispatcher( "/WEB-INF/jsp/telemetry-viewer.jsp" ).forward( req, resp );
    }

    private static int readDaysParam( final HttpServletRequest req )
    {
        final String daysString = req.getParameter( PARAM_DAYS );
        if ( StringUtil.isEmpty( daysString ) )
        {
            return DEFAULT_DAYS;
        }

        try
        {
            final int days = Integer.parseInt( daysString.trim() );
            return Math.max( 1, Math.min( MAX_DAYS, days ) );
        }
        catch ( final NumberFormatException e )
        {
            return DEFAULT_DAYS;
        }
    }
}
