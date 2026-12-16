# Changelog

## [2.0.10] - Release Dec 16, 2026
- security fix GHSA-9ggg-9jpr-w6g4 - account takeover via forgotten password token verification
- security fix GHSA-p293-p93q-9wgj - attribute verification bypass in forgotten password, 
     user activation and change password
- security fix - forgotten password tokens stored in LocalDB, database or LDAP could be 
     accepted more than once when submitted concurrently
- security fix - update profile token verification bypass
- security fix - forgotten password user enumeration via REST attribute response and 
     failed verification timing
- fix helpdesk attribute verification error when values are missing
- fix update profile read-only checkbox writes and photo field validation
- update java and tomcat versions for CVE-2026-114938 (Java4Shell)
- update embedded tomcat to v9.0.125 for onejar/docker artifacts
- update docker image to eclipse-based Java v27.0.1
- update java, angularjs, node and frontend dependencies
- update maven wrapper, maven plugins and build workflow
- password generation default english text changes

## [2.0.9] - Unreleased
- git tag only, not published; same code as 2.0.8 except the version number

## [2.0.8] - Release Feb 21, 2025
- fix issue #711 ERROR_INVALID_FORMID and other errors with 
     recaptcha enabled in chrome and some other browsers
- update embedded tomcat to v9.0.99 for onejar/docker artifacts

## [2.0.7] - Release Jan 18, 2025
- update embedded tomcat to v9.0.98 for onejar/docker artifacts
- update docker image to eclipse-based Java v21.0.5
- update builder to work from Java v11 to v21
- update java and js dependencies
- add basic support for LLDAP ldap directory type
- fix issue #701 - random password generator improvements
- fix issue #697 - html email contains illegal characters

## [2.0.6] - Release May 5, 2023
- update embedded tomcat to v9.0.74 for onejar/docker artifacts
- update docker image to eclipse-based Java v11.0.19
- add post Java v14 support for build and execution of pwm webapp
- update java and js dependencies
- fix illegal url error during email token validation
- fix thread/memory leak during configuration restart
- fix database connection breaking during configuration restart
- add multi-cpu support for response-set hash generation

## [2.0.5] - Release Feb 10, 2023
- update java and javascript dependencies
- update tomcat to 9.0.71 for onejar/docker images
- update java to 11.0.18_10 in docker image
- fix issue #688 - photo download mime type enforcement
- fix issue #689 - XML entity reference attack on log event data
- fix issue #690 - LDAP search filter injection during advanced peoplesearch and helpdesk queries
- fix issue #691 - Helpdesk idle timeout not working
- update default C/R PBKDF2/SHA512 iteration count to 1_000_000

## [2.0.4] - Released Oct 1, 2022
- version check service request frequency fix
- update java and javascript dependencies
- update tomcat to 9.0.67 for onejar/docker images
- update java to 11.0.16.1 in docker image

## [2.0.3] - Released July 30, 2022
- version check service de-serialization error fix
- fix issue with config guide buttons not working on storage selection page

## [2.0.2] - Released July 7, 2022
- add version check service
- update java and npm, dependencies including tomcat 9.0.65 for onejar/docker images.
- fix issue #542 - web actions do not save/load properly if a basic auth password is not included
- fix issue #660 - Shortcut module does not display shortcuts based on …
- fix issue with js dom/ready initialization on helpdesk/peoplesearch page loading
- replace log4j with reload4j (issue #628)

## [2.0.1] - Released March 11, 2022
- Issue #573 - PWM 5081 at the end of user activation ( no profile assigned )
- Issue #615 - Error 5203 while editing/removing challenge policy questions in config editor
- Dependency/Library updates
