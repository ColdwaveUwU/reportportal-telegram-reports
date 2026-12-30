# Working on the plugin

The server part is in `src`: Java 21, a plugin of service-api. The interface is in `ui`: React and TypeScript, loaded by the
page of ReportPortal. The two sides meet in the commands of the plugin and in the settings of a rule.
[contract.json](src/test/resources/contract.json) lists the names they share, and the tests of both sides check it.

## Commands

| Command | What it does |
| --- | --- |
| `./gradlew build` | builds the plugin and runs all the checks. You need JDK 21; Gradle downloads Node.js by itself |
| `./gradlew test` | runs the tests of the server; `--tests '*ConditionTest'` runs one class. The tests start their own PostgreSQL |
| `npm test` in `ui` | checks the types, runs the linter and the tests of the interface; `npx vitest run test/rules.test.ts` runs one file. You need Node.js 20 and `npm ci` |
| `./gradlew -q previewMessage` | prints the messages of the templates in `src/test/resources/preview`, without ReportPortal. To try your own, create a folder `preview` with `launch.properties` and templates: Git ignores it. `-Psend` also sends the messages to the chat `TELEGRAM_CHAT_ID` with the bot `TELEGRAM_BOT_KEY` |
| `npm run dev` and `npm start` in `ui` | rebuild the interface on every change and serve it at `http://localhost:9090`. To see it in a ReportPortal that has the plugin, run `window.RP.overrideExtension('telegram', 'http://localhost:9090')` in the browser console |

## The server

A finished launch goes through the plugin like this:

1. `event/launch` receives the event of ReportPortal and finds the rules that fit the launch (`rule`). Each rule says how long
   to wait for the auto-analysis (`analysis`).
2. After the wait it reads the launch and the rules again, builds the message of each rule by its template (`message`,
   `template`) and checks the condition (`condition`).
3. The queue (`sender`) sends the message and retries when Telegram is busy.

A command (`command`) builds and sends at once. It does not wait, does not retry, and does not look at the condition and the
"Auto-report" of the rule: the user has asked for the message.

| Package | What is in it |
| --- | --- |
| `utils` | transactions, retries, database errors, `*` patterns. Nothing about Telegram or launches |
| `analysis` | the wait for the auto-analysis |
| `comparison` | what has changed since the previous launch |
| `template` | the template language: the kinds of values, their formats, optional parts, the HTML of Telegram |
| `launch` | the values of a launch by their keys, including `previous.`, and the hints for misspelled keys |
| `condition` | the condition language. `ConditionParser` builds a tree of `Expression`; `Quantity` and `Texts` do the comparisons |
| `rule` | the rules of a project, their settings, the encryption of tokens and chats |
| `message` | a whole message: its problems, its notes, and how it is shortened |
| `sender` | the requests to Telegram, the queue, the messages that can get a reply |
| `command`, `event`, `info` | what ReportPortal calls: the commands, the events, the card of the plugin |

- A package may use only the packages above it. The build checks this: `config/checkstyle/import-control.xml`. A new package
  has to be added there.
- `PluginParts` creates all the objects, starts and stops them. `TelegramPluginExtension` is what ReportPortal sees.
- There are two thread pools: one reads the database, the other waits for Telegram. A slow chat delays only its own messages,
  until eight chats are slow at once.
- ReportPortal runs a command inside its own transaction. A command must not open a second connection: many commands at once
  would block each other. Hibernate would also write every rule it has read back to the database, over the changes of other
  users, so `PluginParts` runs all the commands in a read-only session.

## The interface

React comes from ReportPortal: take the hooks from `lib.React`, never import them. The folders of `ui/src/components`:

| Folder | What is in it |
| --- | --- |
| `rules` | what a rule is: its settings, the launches it fits, the conditions of ReportPortal. No React and no requests |
| `common` | what the tab and the launches share: the requests (`api.ts` is the only place with `fetch`), the preview, the look of a Telegram message |
| `settings` | the Telegram tab: the list of the rules, with one hook for each thing the user can do |
| `settings/form` | the form of a rule. `ruleEditor.tsx` puts it together; each part has its own `…Fields.tsx` |
| `settings/controls` | fields that know nothing about rules, such as a list of values or a text with keys |
| `launchReport` | the "Send to Telegram" button of a launch and its window |
| `pluginAuthor` | the name of the author on the card of the plugin |

The linter checks these borders, the hooks and `fetch`.

## How to add…

### …a setting of a rule

1. Add its name to `ruleSettings` in `contract.json`. The tests of both sides fail until both know it.
2. Server: read it in `rule/RuleDetails` into a field of `rule/RuleSettings`.
3. Page: add it to the table in `rules/ruleSettings.ts` and add a field to one of the `settings/form/…Fields.tsx`.
4. If the server has a default for it, return it from `RuleDetails.describe` and add its name to `previewSettings` in
   `contract.json`.

### …a value for templates and conditions

1. Add one line to `launch/LaunchFields`. A value that needs the previous launch is a constant of `launch/ComparedValue`.
2. Choose its kind from `template/Value`: a text, a time, a percent, a number of tests and so on. The kind defines the formats,
   how the value is compared and when it is empty.
3. The value works at once in templates, in conditions and after `previous.`, and the editor lists it under "Launch". To list
   it in another group, change the patterns at the top of `settings/controls/templateKeys.ts`.

The plain fields of a launch, its statistics and its attributes need no code: the plugin takes them as they are.

### …an operator for conditions

- A comparison is a constant of `condition/Sign`. The compiler asks what it does with texts (`Texts.compare`) and what it
  becomes when its sides are swapped (`Sign.turn`): a value written on the left is moved to the right. Numbers
  (`Quantity.compare`) only know "less, equal, greater", so decide there what your operator does with a number.
- An operator that is a word, such as `contains`, also needs a word border and any letter case, as `and` and `or` have in
  `ConditionParser`. Change both `Tokens.anyOf`, which finds a sign in the text, and `Sign.read`, which compares it exactly.
- An arithmetic operator is a constant of `condition/Operator`.
- `condition/ConditionParser` defines what binds tighter.

### …a command

1. Write a class in `command`. `RuleMessageCommand` is the base of the commands that send messages, `SecretsCommand` of those
   that work with tokens and chats. Every user of a project can call any command, so check the rights with `Rights`.
   A command runs in a read-only session: a change of a loaded entity is lost without an error. To write, use SQL, as
   `SavedSecrets` and `SentMessages` do.
2. Add it to the list in `PluginParts` and its name to `commands` in `contract.json`.
3. If the page calls it, add the request to `common/api.ts`.

### …a line of the default message

Change `src/main/resources/message-template/template.txt` and the Russian version in `settings/form/samples.ts`. A test checks
that both have the same lines.

Describe what users can see in [README.md](README.md) and in both guides, `docs/index.html` and `docs/ru/index.html`. The two
guides have the same lines in the same order.

## The version

The version is the Git tag. No file contains it, so there is nothing to edit.

To release, create a tag such as `1.0.3` on a commit and push it: GitHub builds the plugin with this version and publishes the
package. If you move the tag to another commit, GitHub replaces the package. Only a tag of three numbers is published.

The workflow "Build" does it in two jobs. `build` builds the plugin, tests it and hands over the jar, the jar with the sources
and the POM. `publish` uploads exactly these files. It is the only job that can change the packages, so it must not run Gradle,
npm or anything from the repository. If it fails, run it again on the page Actions: it begins with deleting what is there of
this version.

The actions of the workflow are pinned to commits. To update one, take the commit of its new tag and change the comment too.
With a new version of Gradle change `distributionSha256Sum` in `gradle/wrapper/gradle-wrapper.properties` as well.

GitHub runs the checks for a pull request and for a tag. A push to `main` starts nothing, so that the same code is not built
twice. To check a branch without a pull request, start the workflow "Build" by hand on the page Actions.

Between two tags every commit has its own version. `1.0.3-2-g76e3cd3` is two commits after the tag, and `-dirty` at the end
means uncommitted changes. ReportPortal accepts such a build without removing the installed one. To set the version by hand:
`./gradlew build -Pversion=1.0.4`.

The code is compiled against the libraries of ReportPortal 5.13, the latest complete ones in Maven Central, and runs in
ReportPortal 5.15. Spring and Hibernate have the versions of ReportPortal 5.15.
