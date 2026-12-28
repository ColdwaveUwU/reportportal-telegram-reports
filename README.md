# Telegram reports for ReportPortal

A ReportPortal plugin that sends the results of launches to Telegram.

- A message is built by a template of its own in every rule, with a live preview on a real launch.
- A rule is sent by a condition of your own, such as `{passingRate} < 95 or {newFailures} > 0`.
- It is sent when the launch is finished and its auto-analysis is over, or by hand: from a rule or from the list of
  launches.
- It shows what changed since the previous launch of the same name and attributes: new failures and fixed tests.
- All the settings are on one page: Project Settings - Telegram. The plugin itself is in Administrate - Plugins -
  Notifications.

A [step-by-step guide](https://coldwaveuwu.github.io/reportportal-telegram-reports/) with pictures, in English and Russian.

Built for ReportPortal 26.0.x (service-api 5.15). The id of the plugin is `telegram`: it takes the place of the official
Telegram plugin and keeps its rules.

## Templates

A template is Telegram HTML with values of the launch in braces, under the names ReportPortal itself uses. The editor of a
rule lists them with the values of a real launch: type `{` and a part of a name to find one.

| Written | Shown |
| --- | --- |
| `{name}`, `{number}`, `{status}`, `{description}`, `{endTime}` and most of the other fields of a launch in the API | the launch |
| `{statistics$executions$failed}`, the same for `total`, `passed`, `skipped` | the results |
| `{statistics$defects$product_bug$total}`, the same for `automation_bug`, `system_issue`, `no_defect`, `to_investigate` | the defects of a group |
| `{statistics$defects$product_bug$pb001}` | the defects of one type by its locator, the types of your project too |
| `{attributes.branch}`, `{attributes}` | an attribute by its key, all of them |
| `{link}`, `{project}`, `{status.icon}`, `{duration}`, `{passingRate}` | what the plugin adds to the launch |
| `{newFailures}`, `{newFailures.list}`, `{fixed}` | the changes since the previous launch |
| `{previous.number}`, `{previous.statistics$executions$failed}` and any other value after `previous.` | the previous launch |

A value with nothing to show - empty, zero or false - can take its text away:

| Written | Left out |
| --- | --- |
| `Failed: {statistics$executions$failed?}` | the line |
| `Passed 5[, skipped {statistics$executions$skipped?}]` | the text in the brackets |
| `{#newFailures}...{/newFailures}` | everything between, several lines too |

After `|` goes the way to write a value:

| Written | Shown |
| --- | --- |
| `{startTime\|dd.MM.yyyy HH:mm Europe/Berlin}` | a time by a [pattern](https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/time/format/DateTimeFormatter.html#patterns), in UTC without a zone |
| `{duration\|H:mm}` | a duration by its hours, minutes and seconds: `H`, `m`, `s` |
| `{newFailures.list\|20}`, `{description\|200}`, `{passingRate\|0}` | at most so many tests (10 without it), letters or digits after the point |
| `{status\|PASSED=🟢\|FAILED=🔴\|*=⚪}`, `{attributes.branch\|release/*=release\|*=feature}` | a text in place of a value, `*` is anything |

`${name}` is the same as `{name}`. A message with braces that name no value is not sent by hand, so a brace of the text
itself is written `&#123;`.

## Conditions

"When to send" of a rule has the choices of ReportPortal and "By a condition of my own". A condition has the same values:

| Written | Met when |
| --- | --- |
| `{passingRate} < 95 and {newFailures} > 0` | both are; there are also `or`, `not` and brackets |
| `{statistics$defects$product_bug$total} > 10%` | more than 10% of all the tests of the launch are product bugs |
| `{statistics$executions$failed} > {previous.statistics$executions$failed} * 150%` | there are one and a half times more failures than before; there are also `+`, `-`, `/` |
| `{duration} / {previous.duration} > 150%` | the same of the time the launch took |
| `{attributes.branch} = release/*` | one of the values of the attribute is like this, `*` is anything; a text with spaces goes in quotes |
| `{attributes.version} >= 10.1` | the version is; an attribute is always a text, so 10.10 is neither 10.1 nor less than 10.9 |
| `not {previous.number}` | the value is empty, zero or false |

A number is not compared with a value the launch does not have, such as `{newFailures}` of the first launch: that is not met.
A duration is counted in minutes. A message left with no text is not sent either, so `{#newFailures}...{/newFailures}` around
the whole template sends it only when something new has failed.

## Settings

"More settings" of a rule:

- the attributes the previous launch has the same values of, `platform`, `provider` and `version?` by default. One with `?`
  is preferred, not required, and the first of several is preferred most. Without any the launches have only the name in
  common;
- how long the auto-analysis has to be quiet, 3 minutes by default, and how long to wait for it at most, 30 minutes; 0 is not
  to wait;
- any other fields of [sendMessage](https://core.telegram.org/bots/api#sendmessage): `disable_notification:true`,
  `message_thread_id:12`, `link_preview_options:{"is_disabled":true}`.

A chat is a number or `@channel`. The environment variable `TELEGRAM_API_URL` of service-api sets another address of the Bot
API, that of a proxy or of a server of your own.

### The Notifications page

ReportPortal also shows the rules of every notification plugin on its own page, Project Settings - Notifications, and a
plugin cannot turn that off. The switch of Telegram there is the same one, and so are the rules, but only the chat and the
condition can be seen and changed besides what ReportPortal has in every rule. The rest of a rule is kept.

- A rule added there has no bot token and sends nothing until it gets one: the Telegram tab names what a rule lacks. A
  duplicate keeps the token and the message of its original.
- A condition takes the place of "In case", which is not checked then. One that is not understood sends always: the
  Telegram tab names the mistake under the rule.

## Commands

`PUT /api/v1/plugin/<project>/telegram/common/<command>`:

- `previewMessage` - `launchId`, `launchLink`, `messageTemplate`, `condition`, `comparedBy`: returns the `message`, the
  `problems` it cannot be sent with, `isDue` - whether the condition is met - and the `values` a template can show. Without
  a `launchId` it only checks the template and the condition;
- `sendReport` - `launchId`, optional `ruleId`, `text`, `launchLink`, `preview`: sends the report to the chosen rule, or to
  every enabled rule of these launches and attributes, whatever its "When to send" is. The rules whose message could not be
  sent are in `failed` with the reasons. With `preview` it only returns the messages. For members of the project and above.

## Build

JDK 21 is needed.

```sh
./gradlew build
```

The plugin is `build/libs/*-all.jar`: Administrate - Plugins - Upload. ReportPortal does not accept a plugin with the
`version` of the installed one: raise it in `gradle.properties` or remove the installed plugin first, the rules stay in the
project.

A push to `main` builds the plugin on GitHub and publishes it to GitHub Packages as
`io.github.coldwaveuwu:reportportal-telegram-reports`, in place of the old build of the same `version`. Its jar is the same
plugin file, without `-all` in the name: download it under "Assets" on the page of the package. Gradle, Maven and `curl`
need a personal access token.

`./gradlew -q previewMessage` shows the messages of the templates in `src/test/resources/preview` without ReportPortal. A
folder `preview` of your own with a `launch.properties` and templates, which Git ignores, is taken in its place.

## License

Apache License 2.0, see [LICENSE](LICENSE). The licenses of the libraries inside the plugin file are in
[THIRD-PARTY-LICENSES.txt](THIRD-PARTY-LICENSES.txt).

Based on [plugin-telegram](https://github.com/reportportal/plugin-telegram) 1.1.0 by EPAM Systems, licensed under the
Apache License 2.0. The files changed since say so at the top, except this one, `ui/src/metadata.json` and
`src/main/resources/message-template/template.txt`, which cannot hold a note. This is not an official plugin of ReportPortal
and is not endorsed by EPAM Systems.
