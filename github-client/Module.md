# Module github-client

The part of GitHub's protocol that Kombu's bug reporter needs (change in-app-bug-reporter): signing in with the device flow of a GitHub App, renewing the token, looking up the repository and the signed-in user, and creating an issue.

`GitHubClient.requestCode` asks for a device code, `awaitToken` polls for the token at the interval GitHub asks for and limits it to one repository, and `refresh` renews it without a client secret. `createIssue` sends only a title and a text and maps GitHub's answers to the outcomes a report shows. Nothing secret is needed: the client ID of a GitHub App is public.

This module is pure Kotlin/JVM and has no Android dependency.
