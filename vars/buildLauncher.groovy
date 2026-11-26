#!/usr/bin/env groovy

// Returns who launched the current build, e.g. for the "requested by" line of
// the #deployments Slack message of the deploy-* jobs. Resolved from the build
// causes:
//   - a user (also when started through the REST API with a token)
//       -> the user's display name
//   - an upstream job (e.g. the ra-api QA autodeploy)
//       -> "ra-api #2041", prefixed with the user who started that upstream
//          build, if any
//   - anything else (timer, SCM change, remote trigger...)
//       -> the cause description
//
// The result is escaped for Slack: display names are editable by each user, so
// a name such as "<!channel>" must not trigger mentions or break the message.
//
// It never throws: in the deploy jobs it runs in the notification stage, after
// the deployment, so a lookup problem must not turn a successful deployment
// into a failed build.
def call() {
    try {
        return slackEscape(resolveLauncher(currentBuild))
    } catch (Exception e) {
        echo "buildLauncher: could not resolve who started the build: ${e.message}"
        return 'unknown'
    }
}

@NonCPS
String resolveLauncher(build) {
    def causes = build.getBuildCauses()
    String user = firstUser(causes)
    if (user) {
        return user
    }
    for (cause in causes) {
        String upstreamProject = clean(cause.upstreamProject)
        if (upstreamProject) {
            String upstream = "${upstreamProject} #${clean(cause.upstreamBuild)}"
            String starter = upstreamUser(build)
            return starter ? "${starter} via ${upstream}" : upstream
        }
    }
    String description = causes ? clean(causes[0].shortDescription) : null
    return description ?: 'unknown'
}

// Looks for a human in the upstream chain (e.g. someone started ra-api by hand,
// which then triggered deploy-fp-param). Upstream builds may already be
// discarded (job retention is 2 builds), so any lookup failure is ignored.
@NonCPS
String upstreamUser(build) {
    try {
        for (upstreamBuild in build.upstreamBuilds) {
            String user = firstUser(upstreamBuild.getBuildCauses())
            if (user) {
                return user
            }
        }
    } catch (Exception e) {
        // Keep only the upstream job name and number.
    }
    return null
}

@NonCPS
String firstUser(causes) {
    for (cause in causes) {
        String userId = clean(cause.userId)
        if (userId) {
            return clean(cause.userName) ?: userId
        }
    }
    return null
}

// getBuildCauses() returns net.sf.json objects: a missing value can come back
// as JSONNull, which is truthy in Groovy, so normalise it to null.
@NonCPS
String clean(value) {
    String text = value?.toString()?.trim()
    return (text && text != 'null') ? text : null
}

@NonCPS
String slackEscape(String text) {
    return text.replace('&', '&amp;').replace('<', '&lt;').replace('>', '&gt;')
}
