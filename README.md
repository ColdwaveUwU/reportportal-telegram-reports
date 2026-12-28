# Telegram reports for ReportPortal

A ReportPortal plugin that sends the results of launches to Telegram.

- A message is built by a template of its own in every rule, with a live preview on a real launch.
- It is sent when the launch is finished and its auto-analysis is over, or by hand: from a rule or from the list of
  launches.
- It shows what changed since the previous launch of the same name, platform and provider: new failures and fixed tests.
- All the settings are on one page: Project Settings - Telegram.

Built for ReportPortal 26.0.x (service-api 5.15). The id of the plugin is `telegram`: it takes the place of the official
Telegram plugin and keeps its rules.

## Templates

A template is Telegram HTML with values of the launch.

| Written | Shown |
| --- | --- |
| `${LAUNCH_NAME}`, `${LAUNCH_NUMBER}`, `${LAUNCH_LINK}`, `${LAUNCH_DURATION}`, `${PROJECT_NAME}`, `${STATUS_ICON}` | the launch |
| `${TOTAL}`, `${PASSED}`, `${FAILED}`, `${SKIPPED}`, `${PASS_RATE}` | the results |
| `${PRODUCT_BUG}`, `${AUTOMATION_BUG}`, `${SYSTEM_ISSUE}`, `${NO_DEFECT}`, `${TO_INVESTIGATE}` | the defects |
| `${NEW_FAILED}`, `${NEW_FAILED_LIST}`, `${FIXED}`, `${PREVIOUS_LAUNCH_NUMBER}`, `${PREVIOUS_LAUNCH_LINK}` | the changes since the previous launch |
| `${attribute:branch}` | an attribute of the launch by its key |
| `${#FAILED}...${/FAILED}` | the text between, only when the value is neither empty nor zero |

## Commands

`PUT /api/v1/plugin/<project>/telegram/common/<command>`:

- `previewMessage` - `launchId`, `template`, `launchLink`: returns the message and what Telegram would refuse in it;
- `sendReport` - `launchId`, optional `ruleId`, `text`, `launchLink`, `preview`: sends the report to the chosen rule, or to
  every enabled rule the launch fits. For members of the project and above.

## Build

JDK 21 is needed.

```sh
./gradlew build
```

The plugin is `build/libs/*-all.jar`: Administrate - Plugins - Upload. ReportPortal does not accept a plugin with the
`version` of the installed one: raise it in `gradle.properties` or remove the installed plugin first, the rules stay in the
project.

A push to `main` builds the plugin on GitHub, and a new `version` is published to GitHub Packages as
`io.github.coldwaveuwu:reportportal-telegram-reports`. Its jar is the same plugin file, without `-all` in the name; GitHub
gives it out by a personal access token.

`./gradlew -q previewMessage` shows the messages of the templates `preview/*.txt` for the launch of
`preview/launch.properties` without ReportPortal.

## License

Apache License 2.0, see [LICENSE](LICENSE). The licenses of the libraries inside the plugin file are in
[THIRD-PARTY-LICENSES.txt](THIRD-PARTY-LICENSES.txt).

Based on [plugin-telegram](https://github.com/reportportal/plugin-telegram) 1.1.0 by EPAM Systems, licensed under the
Apache License 2.0. The files changed since say so at the top, except this one, `ui/src/metadata.json` and
`src/main/resources/message-template/template.txt`, which cannot hold a note. This is not an official plugin of ReportPortal
and is not endorsed by EPAM Systems.
