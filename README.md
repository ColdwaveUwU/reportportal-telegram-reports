# Telegram reports for ReportPortal

A ReportPortal plugin that sends the results of launches to Telegram.

- A message is built by a template of its own in every rule, with a live preview on a real launch.
- A rule is sent by a condition of your own, such as `{passingRate} < 95 or {newFailures} > 0`.
- It is sent by hand, from a rule or from the list of launches, or by itself when the launch is finished and its
  auto-analysis is over.
- It shows what changed since the previous launch of the same name and attributes: new failures and fixed tests.
- It can end with a text to copy for the one who looks into the failures, and get a reply when that is done.
- All the settings are on one page: Project Settings - Telegram. The plugin itself is in Administrate - Plugins -
  Notifications.

A [step-by-step guide](https://coldwaveuwu.github.io/reportportal-telegram-reports/) with pictures, in English and Russian.

Built for ReportPortal 26.0.x (service-api 5.15). The id of the plugin is `telegram`: it takes the place of the official
Telegram plugin and keeps its rules, which send nothing by themselves until their [Auto-report](#auto-report) is on.

## Templates

A template is Telegram HTML with values of the launch in braces, under the names ReportPortal itself uses. The editor of a
rule lists them with the values of a real launch: type `{` and a part of a name to find one.

| Written | Shown |
| --- | --- |
| `{name}`, `{number}`, `{status}`, `{description}`, `{owner}`, `{endTime}`, `{approximateDuration}` and most of the other fields of a launch in the API | the launch |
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

A line or brackets with several such values go away when all of them have nothing to show. A defect type the launch does not
have counts 0, so mind the spelling of a locator.

After `|` goes the way to write a value:

| Written | Shown |
| --- | --- |
| `{startTime\|dd.MM.yyyy HH:mm Europe/Berlin}` | a time by a [pattern](https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/time/format/DateTimeFormatter.html#patterns); a zone is a name or an offset, such as `CET` or `+03:00`, and without one it is that of the rule |
| `{duration\|H:mm}` | a duration by its hours, minutes and seconds: `H`, `m`, `s`, minutes and seconds in one or two letters; words go in quotes: `H 'hours'` |
| `{newFailures.list\|20}`, `{description\|200}`, `{passingRate\|0}` | at most so many tests (10 without it), letters (1970 without it) or digits after the point (1 without it) |
| `{status\|PASSED=🟢\|FAILED=🔴\|*=⚪}`, `{attributes.branch\|release/*=release\|*=feature}` | a text in place of a value, `*` is anything |

`${name}` is the same as `{name}`. A message with braces that name no value is not sent by hand, so a brace of the text
itself is written `&#123;`.

A message longer than the 4096 characters Telegram takes is shortened: first `{newFailures.list}`, then long values such as
the description. The preview says what and to what length. A template that repeats long values so often that this does not
help has the problem "the message is too long": it is not sent by hand, and an automatic report has the beginning of the
message. A template or a condition that keeps the processor of the server busy for 5 seconds is stopped, and the preview says
so: an ordinary one takes some milliseconds.

## Auto-report

A rule is sent only by hand until its "Auto-report" is switched on, in the list of the rules or in the form. After that
it is also sent by itself when a launch is finished and its auto-analysis is over. Every such rule that fits the launch
sends its own message. Switch it on before a launch ends: a rule switched on while the auto-analysis goes on counts from
the next launch, unless another rule reports this one.

It is off in the rules of the official plugin and of earlier versions too: switch it on where reports have to come by
themselves. In the API it is `"automatic": true` in the `ruleDetails` of a rule.

## Passed launches

A launch with the status `PASSED` can have a short message of its own: the tab "Passed launch" of a rule. It has no text to
copy for a [triage](#triage). Without it such a launch has the same message as the others. In the API it is `passedTemplate`
in the `ruleDetails` of a rule. "When to send" does not depend on it. A `template` of the command `sendReport` takes the
place of either message.

## Triage

A rule with "Triage" on ends its message with a text to copy: a command or a request for the person or the tool that
looks into the failures, such as `/analyze-launch {link}`. It is a plain text with the values of a template; a brace of
its own is `&#123;` here too. In Telegram a tap copies it. It may take half of a message, 2048 characters: a longer one
is left out, and the preview says so.

When the triage is done, the command [`sendReply`](#commands) replies to that message, by the template of the rule and with the
marks the launch has by then. "Send the reply" does the same by hand, in the form of the rule and in the window "Send to
Telegram" of a launch. The message itself is not changed.

It is off until it is switched on in the form of a rule. In the API it is `"triage": true` in the `ruleDetails` of a rule, with
`triageText` - without it nothing is added to the message - and `triageReply`. Without that the reply is
[reply.txt](src/main/resources/message-template/reply.txt).

To find its message again, the plugin keeps the number of it in a table of its own in the database of ReportPortal,
`telegram_message`. The table is made when a rule with "Triage" sends something for the first time. It has neither chats nor
tokens, and a message is forgotten after 90 days. A reply comes as an ordinary message when there is nothing to reply to: the
rule has sent no message about the launch, or sent it before "Triage" was on, to another chat or by another bot, or the
message has been deleted from the chat, or it was a test by a rule that is not saved, or the command that sends it is not
over yet, or the user of the database may not make a table. Version 1.0.9 and the earlier ones do not find the messages of a
newer version, so after going back to them such a reply is an ordinary message.

## Conditions

"When to send" of a rule has the choices of ReportPortal, "There are failed tests" and "By a condition of my own". A
condition has the same values:

| Written | Met when |
| --- | --- |
| `{passingRate} < 95 and {newFailures} > 0` | both are; there are also `or`, `not` and brackets |
| `{statistics$defects$product_bug$total} > 10%` | more than 10% of all the tests of the launch are product bugs |
| `{statistics$executions$failed} > {previous.statistics$executions$failed} * 150%` | there are one and a half times more failures than before; there are also `+`, `-`, `/` |
| `{duration} / {previous.duration} > 150%` | the same of the time the launch took |
| `{startTime} > 2026-12-24T22:00` | the launch began later; a time is in the zone of the rule, or with its own offset: `2026-12-24T22:00+01:00` |
| `{startTime} = 2026-12-24` | it began on this day; a month, an hour or a minute works so too, and for `<` and `>` it is the beginning of it |
| `{attributes.branch} = release/*` | one of the values of the attribute is like this, `*` is anything; a text with spaces goes in quotes |
| `{attributes.version} >= 10.1` | the version is; an attribute is always a text, so 10.10 is neither 10.1 nor less than 10.9 |
| `not {previous.number}` | the value is empty, zero or false |

A number is not compared with a value the launch does not have, such as `{newFailures}` of the first launch: that is not
met. A text the launch does not have is empty: `{attributes.branch} != main` is met without a branch. Small and capital
letters are the same here, unlike the names of launches and the attributes of a rule. `2.4.0` is later than `2.4`.
Beside a percent the difference of two numbers of tests is that of their parts: `{statistics$executions$failed} -
{previous.statistics$executions$failed} > 5%` means five points more, and a plain number beside a written percent is a
percent too: `100% - 5` is 95%. A condition has at most 20000 characters. When the comparison with the previous launch
fails, a condition with its values is met: an extra message is better than a lost one. A duration is counted in minutes. A
message left with no text is not sent either, so `{#newFailures}...{/newFailures}` around the whole template sends it only
when something new has failed.

## Settings

The tab "More" of a rule:

- the attributes the previous launch has the same values of, such as `platform`. One with `?` is preferred, not required,
  and the first of several is preferred most. The first 20 are used, more are a mistake. A new rule has none: the launches
  have only the name in common. A rule without this setting, made on the Notifications page or by an earlier version, has
  `platform`, `provider` and `version?`;
- the time zone of dates, `Europe/Moscow` by default, and the language of the names of months and days, `en` by default;
- a line of `{newFailures.list}`: HTML with `{name}` and `{link}` of a test, `• <a href="{link}">{name}</a>` by default;
- any other fields of [sendMessage](https://core.telegram.org/bots/api#sendmessage): `disable_notification:true`,
  `message_thread_id:12`, `link_preview_options:{"is_disabled":true}`.

A chat is a number or `@channel`. The environment variable `TELEGRAM_API_URL` of service-api sets another address of the Bot
API, that of a proxy or of a server of your own. The address of a request has the bot token in it, so an address with
`http://` sends the token and the messages over the network as plain text: use `https://` for any other computer.

### The bot token and the chat

ReportPortal gives the rules of a project to every user of it. So a rule has the bot token and the chat encrypted (AES-256 in
GCM), and they are read on the server only to send a message. The key is made of the one ReportPortal has for the passwords
of its integrations. A saved token is shown to nobody, a new one can only take its place. The chat is shown to those who may
change the rules: project managers and administrators.

- What the rules have as plain text is encrypted within a minute: after the plugin starts, and whenever such a value gets into
  a rule later. Every user of the project could read such a token before that, and it may stay in the activity of the project
  for good: the older request of ReportPortal, `PUT /api/v1/project/<project>/notification`, writes the rules there as they
  are. So revoke it: send `/revoke` to BotFather and enter the new one. The log names the rule.
- An earlier version of the plugin cannot read such rules. A server that still has it does not send, and after going back to
  it the tokens and the chats are to be entered again. So are they when the key of ReportPortal is lost: by default it is the
  file `secret-integration-salt` in its storage. An earlier version does not know "Auto-report" either: every enabled rule
  sends by itself there.
- The plugin does not write a token to the log. When all of service-api logs at the level DEBUG or TRACE, Java and Spring
  themselves write the addresses of the requests and the values of the queries, which have it: do not show such a log to
  others.

### Delivery

A launch is reported at once, or after the auto-analysis when the project has it on. ReportPortal does not tell when the
analysis ends, so the plugin looks at the defects: the analysis is over when no test is left to investigate, or when nothing
has changed for 3 minutes. After 30 minutes the message is sent anyway.

A message Telegram does not take now is sent again for up to 30 minutes: after the pause Telegram asks for (429), or after 5
seconds and then longer ones when it is broken (5xx) or not reached. The messages of one project keep their order in a chat,
and those of different projects do not wait for each other. A request may take 40 seconds together with its answer. After any
other error the message is given up, since it would fail again or may be in the chat already. The latter goes for a 504 too:
a proxy answers so when it has not waited for Telegram. A message that waits goes by the rule as it is then: with its new
chat, bot token and options, and nowhere when the rule or its "Auto-report" is switched off.

When a launch is run again before its message is sent, one message comes after its new end. No message comes about a launch
that is moved to the debug mode meanwhile. While the database of ReportPortal fails, the messages of a finished launch are
built later, for up to 30 minutes too, and a message that waits for Telegram goes as it was built.

ReportPortal tells plugins about a finished launch, but it drops this news when many launches finish together. So the
plugin looks for finished launches itself, every 30 seconds: one that ReportPortal has not told about in 2 minutes is
reported too, if it has ended less than 30 minutes ago by the clock of the client that reports it. When the news comes
later after all, to the same server, the wait for the auto-analysis begins again. What has been sent or left out by then
stays so: the numbers of defects, and a condition about them, may be of the time before the analysis.

ReportPortal tells nothing about merged launches and about launches of the debug mode, and the plugin leaves them out
too. It knows a merged launch by its start: such a launch appears finished though it began more than a minute earlier.
So a launch that a client uploads as a whole after the run is reported only when ReportPortal tells about it, while one
merged from very short parts, or while the plugin was stopped, may be reported once more. Launches that are merged while
they wait for the auto-analysis are not reported at all; a message that already waits for Telegram still goes.

What is not sent when service-api or the plugin is stopped is taken up by the next start, if the launch has ended less
than 30 minutes ago: the wait begins again, the message is built anew, and the messages of a chat may come in another
order. When the plugin is stopped just before Telegram answers, that message may come twice. The same goes for a server
that cannot reach the database for more than 3 minutes while another one can: the other one takes its launches over.

To know what is reported, the plugin keeps a table of its own in the database of ReportPortal, `telegram_report`, for a day
or two. Without the right to make a table it reports only what ReportPortal tells about. Version 1.0.6 and the ones before do
not know the table: what they have reported is reported again when the newer one is back within 5 minutes. Launches that have
ended before the first start, or while the plugin was away for more than 5 minutes, are not reported: another version may
have done that. The plugin learns the address of ReportPortal for each project, from the launches of this project
ReportPortal tells about. Before the first of them `{link}` is empty in a report the plugin makes by itself. After an update
from 1.0.9 or an earlier version it learns the addresses anew, so the reports of the launches that ended or waited during the
update have no links. The log of service-api names every message that is not sent, or the launch when its messages are not
built yet, and why.

### The Notifications page

ReportPortal also shows the rules of every notification plugin on its own page, Project Settings - Notifications, and a
plugin cannot turn that off. The switch of Telegram there is the same one, and so are the rules, but only the condition can be
seen and changed besides what ReportPortal has in every rule. The rest of a rule is kept.

- In a project created after the plugin was loaded the switch is shown off there until service-api is restarted or it is
  touched, although Telegram is on.
- A rule added there has no chat, no bot token and no "Auto-report": it sends nothing until it gets them on the Telegram tab,
  which names what a rule lacks. ReportPortal refuses a second rule that differs by the name alone, so finish the first one
  before you add another for the same launches.
- A duplicate keeps the chat, the bot token, the message and the "Auto-report" of its original: with that on it sends to the
  same chat at once.
- A condition takes the place of "In case", which is not checked then. One that is not understood, or is too long, sends
  always. The Telegram tab names the mistake under a rule with "Auto-report" and does not switch it on in a rule without.

## Commands

`PUT /api/v1/plugin/<project>/telegram/common/<command>`:

- `previewMessage` - `launchId`, `launchLink` and the settings of a rule: `messageTemplate`, `condition`, `comparedBy`,
  `timeZone`, `language`, `failureLine`, `passedTemplate`, `triage`, `triageText`, `triageReply`. Returns the `message` with
  its `length` and the `limit` of Telegram, the `problems` it cannot be sent with, the `notes` about what is shortened or not
  compared, `isDue` - whether the condition is met - or a `conditionProblem`, the `values` a template can show, the
  `settings` in effect, the `defaultTemplate` and the `defaultReply`. With `"reply": true` the message is the reply after the
  triage. Without a `launchId` it only checks the settings. A `launchLink` has at most 2048 characters here and in the other
  commands. An operator is shown no launch of the debug mode;
- `sendReport` - `launchId`, optional `ruleId`, `text`, `template`, `launchLink`, `preview`: sends the report to the chosen
  rule, or to every enabled rule of these launches and attributes, whatever its "Auto-report" and "When to send" are. A
  `text` is sent in place of the whole message of the rule, a `template` keeps the text to copy of its "Triage", if the
  message has one. The rules whose message could not be sent are in `failed` with the reasons, and nothing is sent again by
  itself. With `preview` it only returns the messages with their chats; those who may not change the rules get `hidden` and a
  mark that changes with the chat. For members of the project and above. The rule chosen by `ruleId` sends also when it is
  switched off. Four commands of all the users send at once on a server, a few more wait up to 5 seconds for their turn, and
  one has 40 seconds for all its rules. What is not sent then is in `failed` too: repeat it with the `ruleId` of each of
  these rules, because without one the command sends to the others again. The log names who has sent what by hand. A `draft`
  tries a rule that is not saved, in place of the saved ones: it has a `ruleName` and `ruleDetails`, as a rule has them.
  Nothing is stored, so nothing can reply to its message later. It is for those who may change the rules;
- `sendReply` - the same parameters without `template`: tells that the triage of the launch is done, in reply to the message
  about it. Only the rules with "Triage" on do that: the chosen one, or every enabled rule of these launches and attributes.
  A `text` takes the place of the reply of the rule. Call it once, when the marks of the launch are final;
- `hideSecrets` - `apiKey`, `chatId`: returns them encrypted for a rule of this project. Do it before a rule is saved through
  the API: a plain value works too, but the users of the project can read it for up to a minute, and
  [longer](#the-bot-token-and-the-chat) in the activity. A token that does not look like `1234567890:AAE-x_1` is refused. For
  project managers and administrators;
- `showChats` - `chatIds`, encrypted as the rules have them: returns the `chats` by these values. For the same users.

To let an AI assistant set up the rules, press "Copy the instructions" under the list of rules, in "Set up with an AI
assistant", and paste them into its chat: they have the address and the project, but no secrets. The same steps for any
ReportPortal are in [docs/llms.txt](docs/llms.txt).

## Build

JDK 21 is needed.

```sh
./gradlew build
```

It also runs the tests of the server and of the interface; `./gradlew assemble` does not. The plugin is
`build/libs/reportportal-telegram-reports-<version>.jar`: Administrate - Plugins - Upload. The version is the tag of Git, such
as `1.0.3`; a build of a later commit has one of its own, such as `1.0.3-2-g76e3cd3`. ReportPortal does not accept a plugin with
the version of the installed one: remove the installed plugin first then, the rules stay in the project.
When service-api runs on several servers, wait half a minute between the removal and the upload: a server looks every
10 seconds whether a plugin is gone, and one that has not noticed it keeps the old build. After the upload reload the pages
of ReportPortal that were open before: they go on with the old form.

A tag such as `1.0.3` on GitHub builds the plugin and publishes it to GitHub Packages as
`io.github.coldwaveuwu:reportportal-telegram-reports` with this version: download the jar under "Assets" on the page of the
package. Gradle, Maven and `curl` need a personal access token. A push to `main` only runs the checks.

How the code is arranged and how to add a setting, a value, an operator or a command: [CONTRIBUTING.md](CONTRIBUTING.md).

## License

Apache License 2.0, see [LICENSE](LICENSE). The licenses of the libraries inside the plugin file are in
[THIRD-PARTY-LICENSES.txt](THIRD-PARTY-LICENSES.txt).

Based on [plugin-telegram](https://github.com/reportportal/plugin-telegram) 1.1.0 by EPAM Systems, licensed under the
Apache License 2.0. The files changed since say so at the top, except this one, `ui/package.json`,
`ui/package-lock.json`, `ui/src/metadata.json` and `src/main/resources/message-template/template.txt`, which cannot hold
a note. This is not an official plugin of ReportPortal and is not endorsed by EPAM Systems.
