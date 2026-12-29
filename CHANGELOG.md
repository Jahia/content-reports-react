# Changelog

All notable changes to this module are documented here.

The format follows [Keep a Changelog](https://keepachangelog.com/en/1.1.0/), and the
module follows [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

This file starts at the change below. For releases before it, see the
[git tags](https://github.com/Jahia/contentReportReact/tags) and their commit history.

## [Unreleased]

## [2.3.0] - 2026-12-29

### Added

- **Access review**, for the server administrators. The page in Content Reports > Users & Groups is about the
  current site, and the one in Administration > Users and Roles is about the whole server. It shows the
  roles of a user, the holders of a role, the API tokens to review and the accounts that nobody uses, with
  a CSV export of each view. It warns when something could not be read. The same data is in GraphQL, in
  `admin.contentReportsAccessReview`, with `siteKey` for one site. The default limits are in
  `org.jahia.modules.contentreports.accessreview.cfg`.
- **Login history**, which the access review needs. The module records the day of the last
  login of each user, because Jahia does not keep it. The README lists the ways to log in that are
  recorded: HTTP Basic, personal API tokens, CAS and SPNEGO are not.
  The history starts when this version starts. The dates are in `/settings/contentReportsLoginHistory`,
  and the folder does not inherit the rights of its parent. A login is deleted after two years
  (`loginHistoryMonths`), also the login of a user who is removed.

## [2.2.1] - 2026-12-28

### Changed

- **The nightly job of the users and groups report is off by default.** To use it, set
  `jahia.contentReports.usersGroups.job.disabled=false` in `jahia.properties` and restart Jahia.
  Existing reports are kept.
- Reports of users and groups are downloaded from the page of the report, with the permission of the
  page. Scripts can read a report with the GraphQL field `admin.contentReportsUsersGroups.fileContent`.
- The folder `report-users-and-groups` is for the reports only. Its rights are set at each report and at
  each start of the module, for the folder, its content and its published copy: server administrators read
  it directly, and the page gives the reports to the users who have its permission. Access entries added
  to this folder are removed. At the start of the module, a folder without report stays as it is.
- The page of the users and groups report lists, opens and deletes the files that the report writes.
  Other files in the folder stay as they are.
- The CSV file of the users and groups report opens the same way in all spreadsheet languages. Values
  that start with `=`, `+`, `-` or `@` are written as text, with an apostrophe before them.
  The page does the same for the reports of earlier versions.

### Fixed

- The page, the GraphQL mutation, the Karaf command and the nightly job give an error when a users and
  groups report cannot be generated. The command also gives one when another report is being generated.
- The page of the users and groups report lists the CSV files of the report, and gives an error when a
  file cannot be deleted. Deleting a report also deletes its published copy.

## [2.2.0] - 2026-11-06

### Added

- **Displayed in some languages only** (Visibility category). Pages and content that editors
  switched off in some of the site's languages (Content Editor, Visibility > Languages, stored
  as `j:invalidLanguages`): title, path, type, the languages each is displayed in and the
  languages it is hidden in. Page Builder draws such content in every language, so the report
  is the place to see it; preview and live leave it out. Languages no longer on the site, and
  an emptied setting, are ignored. Runs on the caller's session, so JCR ACLs apply.

### Changed

- **Users & Groups report: for user administrators.** The report, its menu entry and its GraphQL
  fields (`admin.contentReportsUsersGroups`) require the server permission `adminUsers`.

### Fixed

- Reports ran on the site the server resolved for the request instead of the site selected in
  jContent: on an instance where sites share the server name `localhost` (Jahia Cloud, local
  Docker), every report title, default search path and path picker showed `systemsite`. The
  panel now reads the site, language and UI language from jContent, and remounts when the site
  changes.

- **By date** (report 2) answered a server error on every run, and **By status** (6) and **Content
  marked for deletion** (24) as soon as they had a row to label: they read a resource bundle the
  module never shipped. Month names now come from Java in the report language, and the status
  labels ship in `resources/contentReportReact*.properties` (en, fr, de, es, it, pt), read with the
  module's own class loader; a language without a file gets English, never the server's locale.
  A unit test checks every language file.

- **Before date** and **By author and date** check their dates (`yyyy-MM-dd`, the format of the
  date fields) and answer "Invalid date, expected yyyy-MM-dd" otherwise; a user name containing an
  apostrophe finds that user's content.

## [2.1.0] - 2026-09-04

### Added

- **Modules deployed on site** (System category). One row per module deployed on the selected
  site: id, name, version, module type, bundle state, how it is deployed — the site's template
  set, a module installed on the site, or a dependency pulled in transitively — and how many
  component types it declares.

- **Component usage** (System category). For every deployed module, each component type it
  declares and how many nodes of exactly that primary type exist under the site. Components
  with zero instances are listed too; that is the point of the report. Counts run on the
  caller's session, so JCR ACLs apply.

### Changed

- Report tables now honour a column's declared `type` when sorting (`number`, `date`,
  `boolean`), and render a numeric `0` as `0` rather than as an empty cell. Columns without a
  declared type keep the previous positional behaviour, so existing reports sort exactly as
  before.
- `.eslintrc.json` is now a root config, so a checkout nested inside another checkout of the
  module (as `maven-release-plugin` does) no longer picks up the parent's ESLint plugins twice.

### Notes

- A *component* is a concrete, non-mixin node type extending `jnt:content`, resolved from the
  node type registry by module id. Templates, mixins and page types are not counted.
- Component usage runs one `rep:count` query per component type. Fast on an indexed
  repository; proportionally more work on a site with many modules.

## [2.0.2] - 2026-09-02

### Added

- **Site overview — detailed content activity log.** The Content Activity block showed
  only counters; it now also lists the content behind them. A collapsible table reports
  every `jmix:editorialContent` node created, modified or published in the last 30 days,
  with its creation, last-modification and last-publication dates and the user
  responsible for each event. Per-row tags mark which of the three events actually fell
  inside the window.

  The table is sortable on any column, filterable per event type, paginated, and each
  path links into jContent. Results are capped at the 500 most recently touched items,
  with the full total reported separately so a truncated list says so.

- **CSV and JSON export** for the activity log, matching the export options the other
  report tables already offer. The JSON payload is projected through an explicit field
  list, so it carries the reported columns only, in a stable order.

- **GraphQL:** `recentActivity` and `recentActivityTotal` on
  `admin.contentReports.overview`. Purely additive — no existing field changed shape or
  nullability.

### Notes

- The activity list is built from two JCR-SQL2 queries merged by node identifier:
  `jmix:editorialContent` filtered on `jcr:created`/`jcr:lastModified`, and
  `jmix:lastPublished` filtered on `j:lastPublished`. The second query is required
  because publishing updates neither `jcr:created` nor `jcr:lastModified`, so a node
  published inside the window can fall outside the first query.
- Queries run on the caller's session (`getCurrentUserSession`), so JCR ACLs filter the
  rows. No system session is used, and the table cannot surface content the current user
  is not allowed to read.
- The existing `publishedContentLast30Days` counter also counts technical nodes such as
  a site's `/users` and `/groups` folders, so it can read higher than the number of rows
  in the table. The counter is unchanged; only the new table excludes them.

## [2.0.1] - 2026-06-15

## [2.0.0] - 2026-04-30

## [1.1.0] - 2026-04-29

[Unreleased]: https://github.com/Jahia/content-reports-react/compare/2_3_0...HEAD
[2.3.0]: https://github.com/Jahia/content-reports-react/compare/2_2_1...2_3_0
[2.2.1]: https://github.com/Jahia/content-reports-react/compare/content-reports-react-2.2.0...2_2_1
[2.2.0]: https://github.com/Jahia/contentReportReact/compare/content-reports-react-2.1.0...content-reports-react-2.2.0
[2.1.0]: https://github.com/Jahia/contentReportReact/compare/content-reports-react-2.0.2...content-reports-react-2.1.0
[2.0.2]: https://github.com/Jahia/contentReportReact/compare/content-reports-react-2.0.1...content-reports-react-2.0.2
[2.0.1]: https://github.com/Jahia/contentReportReact/compare/content-reports-react-2.0.0...content-reports-react-2.0.1
[2.0.0]: https://github.com/Jahia/contentReportReact/compare/contentReportReact-1.1.0...content-reports-react-2.0.0
[1.1.0]: https://github.com/Jahia/contentReportReact/releases/tag/contentReportReact-1.1.0
