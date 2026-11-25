<%--
 ~ Password Management Servlets (PWM)
 ~ http://www.pwm-project.org
 ~
 ~ Copyright (c) 2006-2009 Novell, Inc.
 ~ Copyright (c) 2009-2023 The PWM Project
 ~
 ~ Licensed under the Apache License, Version 2.0 (the "License");
 ~ you may not use this file except in compliance with the License.
 ~ You may obtain a copy of the License at
 ~
 ~     http://www.apache.org/licenses/LICENSE-2.0
 ~
 ~ Unless required by applicable law or agreed to in writing, software
 ~ distributed under the License is distributed on an "AS IS" BASIS,
 ~ WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 ~ See the License for the specific language governing permissions and
 ~ limitations under the License.
--%>
<%--
       THIS FILE IS NOT INTENDED FOR END USER MODIFICATION.
       See the README.TXT file in WEB-INF/jsp before making changes.
--%>
<%@ page import="password.pwm.receiver.SummaryBean" %>
<%@ page import="password.pwm.receiver.TelemetryViewerServlet" %>
<%@ page import="java.time.Instant" %>
<%@ page import="password.pwm.receiver.PwmReceiverApp" %>
<%@ page import="password.pwm.receiver.ContextManager" %>
<%@ page import="password.pwm.util.java.JavaHelper" %>
<%@ page import="password.pwm.util.java.PwmNumberFormat" %>
<%@ page import="password.pwm.util.java.StringUtil" %>
<%@ page import="password.pwm.util.java.TimeDuration" %>
<%@ page import="java.util.Map" %>
<%@ page import="javax.servlet.jsp.JspWriter" %>
<%@ page import="java.io.IOException" %>

<%!
    // all values shown on this page come from anonymous telemetry submissions, so always escape them
    private static String esc( final Object value )
    {
        return value == null ? "" : StringUtil.escapeHtml( value.toString() );
    }

    private static void countTable(
            final JspWriter out,
            final String title,
            final String label,
            final Map<String, Long> counts,
            final PwmNumberFormat format
    )
            throws IOException
    {
        out.println( "<h2>" + esc( title ) + "</h2>" );
        out.println( "<table class=\"sortable\">" );
        out.println( "<thead><tr><th>" + esc( label ) + "</th><th>Count</th></tr></thead>" );
        out.println( "<tbody>" );
        if ( counts != null )
        {
            for ( final Map.Entry<String, Long> entry : counts.entrySet() )
            {
                final long count = entry.getValue() == null ? 0 : entry.getValue();
                out.println( "<tr><td>" + esc( entry.getKey() ) + "</td>"
                        + "<td class=\"number\" data-sort=\"" + count + "\">" + esc( format.format( count ) ) + "</td></tr>" );
            }
        }
        out.println( "</tbody>" );
        out.println( "</table>" );
    }
%>
<!DOCTYPE html>
<%@ page contentType="text/html" %>
<% SummaryBean summaryBean = (SummaryBean)request.getAttribute(TelemetryViewerServlet.SUMMARY_ATTR); %>
<% PwmReceiverApp app = ContextManager.getContextManager(request.getServletContext()).getApp(); %>
<% PwmNumberFormat format = PwmNumberFormat.forLocale( request.getLocale() ); %>
<html lang="en">
<head>
    <meta charset="UTF-8">
    <meta name="viewport" content="width=device-width, initial-scale=1">
    <title>Telemetry Data</title>
    <link href="data-service-style.css" rel="stylesheet" type="text/css"/>
    <script src="sorttable.js" defer></script>
</head>
<body>
<div>
    <h2>Server Info</h2>
    Current Time: <%= esc( JavaHelper.toIsoDate( Instant.now() ) ) %>
    <br/>
    Up Time: <%= esc( TimeDuration.fromCurrent( app.getStartupTime() ).asLongString( request.getLocale() ) ) %>
    <br/>
    <% if (app.getSettings().isFtpEnabled()) {%>
    <% Instant lastIngest = app.getStatus().getLastFtpIngest(); %>
    Last FTP Ingestion: <%= lastIngest == null ? "n/a" : esc( JavaHelper.toIsoDate( lastIngest ) ) %>
    <br/>
    Last FTP Status: <%= esc( app.getStatus().getLastFtpStatus() ) %>
    <br/>
    FTP Files On Server: <%= esc( app.getStatus().getLastFtpFilesRead() ) %>
    <br/>
    <% } %>
    Servers Registered: <%= esc( format.format( app.getStorage().count() ) ) %>
    <br/>
    Servers Shown: <%= esc( format.format( summaryBean.getServerCount() ) ) %>
    <br/>
    <h3>Counters</h3>
    <% for ( final Map.Entry<String, String> entry : app.getStatisticCounterBundle().debugStats().entrySet() ) { %>
    <%= esc( entry.getKey() ) %>: <%= esc( format.format( Long.parseLong( entry.getValue() ) ) ) %><br/>
    <% } %>
    <h3>Events/Second</h3>
    <% for ( final Map.Entry<String, String> entry : app.getStatisticRateBundle().debugStats().entrySet() ) { %>
    <%= esc( entry.getKey() ) %>: <%= esc( entry.getValue() ) %><br/>
    <% } %>
    <br/>
    <h1>PWM Telemetry Data</h1>

    <%--
        The "days" form and the per-site "Summary Data" table are intentionally disabled.  This page is public, and the
        per-site table exposes each installation's site description and details.  The servlet still accepts ?days=n
        (limited to 1-3650).
    --%>
    <% countTable( out, "Versions", "Version", summaryBean.getAppVersionCount(), format ); %>
    <% countTable( out, "Deployment Type", "Deployment Type", summaryBean.getDeploymentCount(), format ); %>
    <% countTable( out, "LDAP Vendors", "Ldap", summaryBean.getLdapVendorCount(), format ); %>
    <% countTable( out, "App Servers", "App Server Info", summaryBean.getAppServerCount(), format ); %>
    <% countTable( out, "OS Vendors", "OS Vendor", summaryBean.getOsCount(), format ); %>
    <% countTable( out, "DB Vendors", "DB Vendor", summaryBean.getDbCount(), format ); %>
    <% countTable( out, "Java VMs", "Java VM", summaryBean.getJavaCount(), format ); %>
    <% countTable( out, "Settings", "Setting", summaryBean.getSettingCount(), format ); %>
    <% countTable( out, "Statistics", "Statistic", summaryBean.getStatCount(), format ); %>
</div>
</body>
</html>
