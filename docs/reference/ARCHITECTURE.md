<p align="center"><img src="../../branding/bookcovermatcher-plus.svg" width="44" height="44" alt="BCM Plus open book"></p>

<h1 align="center">Architecture and developer notes (v2.6.0)</h1>

<p align="center"><a href="../../README.md">BCM Plus</a> · <a href="../README.md">Guides</a> · <a href="../ARCHITECTURE.md">Architecture</a> · <a href="../FILE_INDEX.md">Files</a></p>

<details>
<summary>On this page</summary>

- [Dev.2 packaged policies](#dev2-packaged-policies)
- [Bundled plugins](#bundled-plugins)
- [Layers](#layers)
- [Capture and workbook records](#capture-and-workbook-records)
- [Online providers](#online-providers)
- [Reverse-image discovery](#reverse-image-discovery)
- [Saved-data invariants](#saved-data-invariants)
- [Batch operations](#batch-operations)
- [Image status and OCR text](#image-status-and-ocr-text)
- [Offline matching](#offline-matching)
- [Online pipeline](#online-pipeline)
- [Navigation and state](#navigation-and-state)
- [Testing](#testing)
- [Native OCR core](#native-ocr-core)
- [OneDrive (v2.6.0)](#onedrive-v260)
- [Known architectural limits](#known-architectural-limits)
- [Record changes](#record-changes)
- [Google Drive import](#google-drive-import)
- [Dev.2 native and diagnostics readiness follow-up](#dev2-native-and-diagnostics-readiness-follow-up)
- [Workbook source UI architecture](#workbook-source-ui-architecture)

</details>

> Google Drive offers [file selection](#google-drive-import) via Google Picker and Android Files. OneDrive retains AppAuth browser authorization with PKCE and in-memory sessions. Earlier GIS and MSAL setup and test evidence are historical. The account-wide Google Drive browser has been retired. AppAuth is used only for personal OneDrive.

## Dev.2 packaged policies

Root PRIVACY_POLICY.md and TERMS_AND_CONDITIONS.md join the existing deterministic syncLicenseAssets task. MoreScreen inserts PolicyControls between the licence controls and Author. Policy and licence tab groups share PackagedDocumentReader while retaining separate document identities. Reader content is loaded from APK assets; opening policies does not fetch the website or require login. Absolute HTTPS links have unambiguous destinations in the offline renderer. Document publication is coordinated separately with the website.

The policy audit distinguishes automated SauceNAO uploads from the manual IQDB browser/result-import workflow. Google Drive, OneDrive, OCR, provider selection and saved data behaviour are unchanged by this checkpoint. Existing provider content risks remain tracked for stable release.


The capture, record editor and search descriptions below follow the current development build. Versioned sections retain earlier implementation and test evidence.

## Bundled plugins

The app owns the registry, lifecycle and Compose settings. The pure Kotlin `:plugin-api` module defines descriptors, information cards and catalogue contributions. A manual descriptor import selects a registered implementation. GitHub builds generate a registry from the included platform group classes and create fetch adapters on activation, while `:plugins:demo` demonstrates the contract in debug builds. See the [developer guide](../guides/BUNDLED_PLUGINS.md).

## Layers

```
UI (Compose)                MainViewModel (AndroidViewModel)          Services
────────────────            ─────────────────────────────────         ───────────────────────────
AppScreen / bottom nav  ──▶ UiState (StateFlow)                   ┌─ CameraController (CameraX)
HomeScreen / SearchScreen    camera, workbook, results,            ├─ OrtClipEmbedder (ONNX)
WishlistScreen               folders/sessions/bookmarks,            ├─ OnlineSearchController
MoreScreen                   dialogs, prompt/toast                  │   ├─ PaddleOCR / Chrome Lens
WorkbookCommentsScreen       │                                      │   └─ catalogues (JVM HTTP)
ProductResultCard            │                                      ├─ WorkbookCommentsController
OnlineSearchPanel            ├─ offline: CatalogBuilder +           │   (legacy note images, cache)
dialogs                      │            CatalogIndex              └─ WishlistRepository (file store)
                             ├─ library: WishlistRepository
                             └─ online: OnlineSearchController.ui (mirrored)
```

* `core/` is plain Kotlin/JVM: no `android.*` imports. It is covered by the desktop JVM suite.
* `core/excel/comments/` (v2.3.0) reads the legacy note images of a package — relationship discovery,
  comments XML, VML note shapes, media validation, diagnostics (`CommentImageScanner`) — and
  `data/CommentImageCache` stores the result per workbook hash. `WorkbookCommentsController` runs it off
  the main thread; `ui/WorkbookCommentsScreen` opens the viewer and record editor.
* `core/excel/comments/CatalogueTable` + `SheetCells` discover a catalogue table from its **own header
  row** (no sheet name or column index is hardcoded) and `ImageIndex`/`WorkbookAnalyzer` join it with the
  verified comment→media associations; `ui/WorkbookBrowserPanels` renders the search/filter/sort/export
  UI and `core/export/ImageManifest` writes the CSV.
* `data/WorkbookLibrary` owns the **Saved workbooks** copies (`files/workbooks/<id>.<ext>`) and their
  `library.json` (display name, pin, recency, last parsed counts). Identity is the id/hash, never the
  display name; `ui/WorkbookLibraryScreen` is its surface.
* `core/excel/comments/WorkbookComparison` (v2.3.0) diffs two `WorkbookMetrics` by **worksheet name**
  (never by position): presence, workbook order, visibility, declared used range (`SheetCells.dimension`
  reads `<dimension>` without loading cells), comment/link/unresolved/media counts, and catalogue
  record/header differences. Counts that cannot be established stay `null` and render as *unknown*.
  `MainViewModel.runComparison` builds both sides on `Dispatchers.IO` reusing `CommentImageCache`, and
  `ui/WorkbookComparisonScreen` shows the result. It is metadata-level only — no cell diff, no macros.
* `MainViewModel` owns the single `UiState`; tab selection and dialog state live there. It never
  stores authoritative saved data in memory.
* `SearchScreen` in `MainScreen.kt` selects a view over the current controller state. The three tabs are **Workbook**, **Online** and **Bookmarks**. `MainViewModel.selectSearchTab` changes the view without creating a saved session.

* The two result cards (**v2.3.1**) are one implementation. `ui/ResultCardParts`
  (`ExpandChevronButton`, `DescriptionBlock`, `ResultDetails`, `DetailLine`, `ResultActionChip`) is
  shared by the Search card (`ProductResultCard` over `ProductResultUi`) and the Wishlist bookmark card
  (`SavedItemRow` over `SavedItemUi`), and `core/wishlist/BookmarkPresentation` derives the author line,
  the price/identifier caption, the source chip and the match-type wording from the stored fields — the
  circle is only a display fallback and never becomes an artist. `SavedItemRow` adds only what a saved
  record has: selection, the tags row, edit/remove and the added-at caption. A new field therefore has
  to be added to both mappings; the layout cannot drift again.
* The source-location feature (**v2.4.0-dev.1**) is pure core plus a thin overlay:
  `core/excel/comments/SourceLocation` turns the models the parser already produced (an `ImageRow`'s
  verified `MediaAssociation`s, a `LegacyCommentEntry`'s own `ref`, a detected `CatalogueRecord`) into a
  `Candidate(sheetName, sheetPath, cell, row, column)` — or into `Unreferenced`, `Unresolved` or `Unknown`
  when nothing is proven. `SheetWindow`/`SheetWindows` turn the cells of one sheet into a small window
  around a target row (every column the worksheet uses, the catalogue header carried separately, each cell with
  its own format and hyperlink — see the v2.4.0 note below). The controller reads a
  sheet once into `sheetCells` (cleared on open/rescan/close) and guards the result with the workbook
  hash, so a late read for another workbook is dropped. `WorkbookCommentsUi.source` holds the overlay and
  its transitions are pure functions (`openSource`, `sourceLoading`, `sourceWindow`, `sourceFailed`,
  `closeSource`), which is what the unit tests drive.
* **v2.4.0-dev.2** adds one shared layer, `core/catalog/`, instead of five feature-specific pipelines:
  * `CatalogField` is the canonical field list (Title, Circle, Artist, Product ID, URL, Price, Description,
    Publication date, Tags). Circle and Artist are two fields and nothing merges them.
  * `ColumnMappingProfile` maps a header **name** to a field — one column set per worksheet identity, plus the
    optional workbook-wide set a schema-1 profile carries; `ColumnMappings.resolve` turns it into a
    `ResolvedMapping` per worksheet and reports `HEADER_MISSING`, `HEADER_AMBIGUOUS`, `SHARED_HEADER` and
    `REQUIRED_UNMAPPED`. A field is resolved only when exactly one column carries the mapped header, so an
    ambiguous mapping leaves the field **unmapped** rather than picking a column. `ColumnMappingCodec` is a
    pure JSON codec over the existing `MiniJson` (schema 2, both forms read); `data/ColumnMappingStore` writes
    `files/mappings/profiles.json` (temp file + rename, never overwritten on a read failure).
  * `WorkbookCatalogBuilder.build(sha, sheets, tables, images, profile)` produces `CatalogEntry`s keyed by
    **worksheet part path + row** (the same identity v2.4.0-dev.1 used for a source location) and attaches
    the images the comment scanner already verified. It reads no file and infers nothing: a value is
    `MAPPED`, `MISSING`, `UNMAPPED` or `AMBIGUOUS`, and a cover exists only when an association is verified.
  * Four pure consumers read that catalog: `HealthReportBuilder` (findings with a stable id, severity,
    evidence and a resolution class), `CollectionAnalyticsBuilder`, `CollectionTimelineBuilder` and
    `GalleryView` (filtering/sorting). `CatalogDates` parses the date formats the app actually sees and
    returns null for anything ambiguous, so a date is never guessed.
  * `WorkbookCommentsController.refreshInsights` builds the catalog and all four results in one
    `Dispatchers.IO` pass, guarded by the workbook hash (`insightsBelongTo`), and stores them together on
    `WorkbookCommentsUi`. Applying a profile, saving one or rescanning rebuilds them; nothing is recomputed
    per recomposition, and the UI converts nothing itself.
* **v2.4.0-dev.3** completes the column and date model instead of patching the screens:
  * `CatalogueReader.fromCells` now keeps every column between the first and the last header, including one
    whose header cell is blank when it carries data, so a blank header can no longer shift every value to its
    right by one. `CatalogueField` keeps `index` (position in a record's `values`) and `column` (source
    column) apart, and `label` names an unnamed column by its letter.
  * `SheetWindows.MAX_COLUMNS` went from 16 to 96: the source view draws every column a real worksheet uses
    instead of the sixteen nearest the target, and `SheetWindow.hiddenColumns` reports the remainder when a
    sheet is wider than the bound, so a wide sheet is never silently shortened.
  * `TimelineDates` holds the date-column model: `SheetDateChoice` (published/acquired header per worksheet),
    `TimelineDateSettings` (per workbook SHA-256, so a shared mapping profile cannot carry a date choice into
    another workbook), and `DateColumnReport`/`DateColumnState` (READY, NOT_SET, HEADER_MISSING,
    HEADER_AMBIGUOUS, NO_READABLE_DATES) computed by a pure `inspect`. `TimelineDateCodec` +
    `data/TimelineDateStore` persist it as header names in `files/mappings/dates.json`.
  * `CollectionTimelineBuilder.published`/`acquired` read **only** the chosen column (never the mapped
    `PUBLISHED` field, never each other's column), and `CatalogDates.parse(raw, allowSerial = true)` reads an
    Excel serial in exactly those columns. `CollectionTimeline.dateColumns` carries the per-worksheet evidence
    into the UI.
  * The gallery grid owns a `LazyGridState` and resets it from `WorkbookCommentsUi.galleryOrderKey`
    (workbook + sort + direction + filters), so a dataset/order change returns to the first card while a
    thumbnail decode or a dialog does not move the user.
  * `CatalogueView.CARDS`/`TABLE` on `WorkbookCommentsUi` picks the record cards or the worksheet table; the
    table shares one `ScrollState` between its header row and every data row and keeps its rows lazy.
* **v2.4.0-dev.4** makes the two reports scopeable and the timeline filterable, without duplicating a
  pipeline:
  * `SheetScope` is the selection model: a set of worksheet **identities** (`SheetScope.keyOf(path, name)` —
    the package part path, or `name:<display>` when the analysis could not read the path) where an empty set
    means every worksheet. `WorkbookCatalog.sheetChoices`/`sheetKeys` expose the selectable worksheets and
    the identities to reconcile against; `SheetScope.reconciled` drops identities the workbook no longer
    has, and falls back to *all* when nothing survives.
  * `HealthReportBuilder.build(catalog, analysis, model, scope)` and
    `CollectionAnalyticsBuilder.build(catalog, scope)` **calculate** for the scope: scoped entries/tables/
    mappings/issues feed the same code paths, so every summary count, chip, breakdown and cover total comes
    from the scoped record list. Worksheet-specific findings are filtered by scope; package-wide ones (scan
    limit, parsing diagnostics, unreferenced media) are reported for the whole-workbook scope only.
  * `WorkbookCommentsUi.healthScope`/`analyticsScope` are independent, edited through a draft
    (`ScopeDialogUi`) so a mis-tap costs nothing until it is applied. `WorkbookCommentsController`
    recalculates both reports off the main thread from the catalog already in memory
    (`rebuildScopedReports`, guarded by a monotonic `scopeRevision` plus the workbook hash and catalog
    identity), and reconciles the selection before every full rebuild.
  * `TimelineFilter` (query + from/to year) with `TimelineFiltering.apply` producing a `TimelineView`
    (filtered timeline + the count of undated records the range could not judge). Filters are stored per
    `TimelineMode` (`WorkbookCommentsUi.timelineFilters`), so Published and Acquired never share one.
  * `WorkbookCommentsUi.timelineOrderKey` (workbook + mode + direction + filter) drives the timeline's owned
    `LazyListState`, exactly as `galleryOrderKey` drives the grid: the mode switch, an ordering change and a
    filter change return to the top, and nothing else moves the list.
  * `InsightsTab` order is HEALTH, ANALYTICS, GALLERY, TIMELINE, FIELDS — the displayed order **is** the
    enum order, so there is no second list to keep in sync (pinned by `InsightsOrderTest`).
* **v2.4.0** adds the number-format layer and the gallery's own worksheet scope, and removes a mode:
  * `core/excel/comments/NumberFormats` reads what a numeric cell **is** from the workbook rather than from
    its value: `WorkbookStyles.read(zip)` parses `xl/styles.xml` (`numFmts/numFmt` + `cellXfs/xf@numFmtId`,
    resolved through the ECMA-376 built-in table) and `workbookPr@date1904` once per package;
    `NumberFormatCodes` classifies a custom code by its own tokens (`y`/`d`/`h`/`s`/`m`, `%`) after removing
    quoted literals, escapes and colour brackets; `CellNumberFormat.display` renders a serial as
    `2024-01-01` / `2024-01-01 14:30` (honouring the 1900/1904 epoch, and refusing serials 0 and 60) or a
    fraction as `12.35%` (scaled once, capped at two decimals).
  * `SheetCells` now keeps each cell's `s` index and whether it is numeric (`CellValue.styleIndex/numeric`);
    `CatalogueReader.fromCells` fills `CatalogueRecord.displayValues` beside the untouched `values`, and the
    Catalogue table and cards draw `display`, while filters, search, the canonical catalog, the timelines and
    the export keep the stored text. `CatalogueTable.valuesOf`/`matches` and
    `ImageIndex.matchesCatalogueFilters` read the display text, so the filter picker and its matching agree.
  * `WorkbookAnalysis.date1904` carries the workbook's own date system into `CatalogDates.parse`, so the
    table, the date-column preview, both timelines and the analytics' year buckets read a serial the same way.
  * `GalleryFilter.sheets` is a `SheetScope`, so the Gallery selects all/one/several worksheets by
    **identity**; `GalleryView.rows` filters on it before any other filter, `WorkbookCommentsUi.galleryEligible`
    is the count line's denominator, and `galleryOrderKey` includes `SheetScope.key` so a scope change resets
    the grid while an unrelated recomposition does not. `ScopeTarget.GALLERY` reuses the one worksheet picker;
    the gallery's selection lives in its filter (`WorkbookCommentsUi.scopeOf`/`scopeCommitted` read and write
    it there), so the bar and the dialog cannot disagree.
  * `TimelineMode` has exactly `PUBLICATION` and `ACQUISITION`: the `IMPORT` mode and
    `CollectionTimelineBuilder.imported` are gone. Import timestamps remain workbook metadata
    (`WorkbookLibraryEntry.importedAt`, `WorkbookCommentsUi.importedAt`); nothing turns them into a timeline.
  * `CatalogField.DEFAULT_ORDER` + `core/catalog/DefaultOrder` give the Timeline its tie-break: the date stays
    the primary key, and records that share one are ordered by the user's chosen column (`DefaultOrderValue`:
    numbers as numbers, text after numbers, blanks last), then by the verified source identity.
    `CollectionTimelineBuilder.entriesInOrder`/`ordered` apply that in either direction, so flipping
    newest/oldest never reverses the tie-break; `TimelineEntry.defaultOrder` carries the workbook's own text.
  * `core/catalog/InsightsView` + `data/InsightsViewStore` persist the three worksheet scopes and each
    timeline's year range per workbook (SHA-256) in `files/mappings/insights-views.json`. `WorkbookCommentsUi`
    maps them in both directions (`persistableView`/`restoredView`), and the controller writes only from the
    actions that change them — never from a rebuild — so opening, scrolling or restoring cannot rewrite it.
  * Numeric display is one rule: `Formatting.decimal` (≤ 2 decimals, trailing zeros dropped) is used by
    `NumberFormats` for a cell whose format declares decimals (`CellFormatKind.NUMBER`) and by the similarity
    score, while `General`/integer cells and identifiers are never reformatted. `GallerySort` lost its
    `COVER` entry: cover state is a filter over the verified association, not an ordering.
  * `core/excel/comments/SheetLinks` reads a worksheet's `<hyperlinks>` with its `.rels`: an external target
    comes from the relationship (`TargetMode="External"`), an internal one from `location`, a `ref` range is
    expanded (bounded by `CellLink.MAX_RANGE_CELLS`) and anything unresolvable yields no link.
    `CatalogueRecord.links` holds them **by source column**, `CellPeekUi` carries one cell's value and link
    (identified by worksheet + row + column, never by screen position), and `WorkbookCommentsController`
    copies the displayed text or opens the destination (browser for `http(s)`/`mailto`, the source overlay for
    `Sheet!Cell`). `ui/WorkbookBrowserPanels.TableCell` is the tappable, underlined cell.
  * A rescan rebuilds in place: `reloadingForRescan()` drops everything derived from the old bytes and keeps
    every user choice, `analysisLoaded()`/`reloadFailed()` settle the busy state, and the controller calls
    `refreshInsights()` after a successful scan when `wantsInsights` — the report screens no longer depend on
    a re-entry into the directory. `analyticsLoaded`/`reloaded` deliberately do not touch profiles, scopes,
    filters or the mapping draft.
  * `WorkbookCommentsUi.mappingFor(table)` is the mapping one worksheet is read with — what was applied to it, else
    the selected profile's entry for it, else its detected headers — so a manual choice (including a different
    Default order column) survives a rebuild or a rescan; `isDetectedMapping` and `mappingSourceLabel` are what the
    Fields screen shows. The shared header no longer has a "Sheets" button: the worksheet picker belongs to the
    section that filters by it.
  * **v2.4.0 final round — the source preview reads through the same layer, and the mapping is persisted:**
    * `SheetWindowCell(text, display, link)` is one cell of the source window: the **stored** text (never
      rewritten), the same cell as the workbook **displays** it, and the workbook's own hyperlink. `display`
      comes from `WorkbookStyles.display(styleIndex, text, numeric)` — the identical call
      `CatalogueReader.fromCells` makes — so the two views cannot disagree; `SheetWindowRow.values`/`displays`
      stay aligned with `SheetWindow.columns`, and `SheetWindow.headerCells` carries the header row's cells
      (with their links) when it sits outside the window, with `headerValues` derived from them.
    * `SheetWindows.build(…, styles, links)` is the only builder; omitting both parameters (a fixture, or a
      package without `xl/styles.xml`) leaves every cell showing exactly the stored text. `SheetWindow.cellAt(row,
      column)` looks a cell up by **source identity** — the header row included — and returns null for anything
      the window does not draw, which is what keeps a tap from ever describing a different cell.
    * `WorkbookCommentsUi.peekSourceCell(window, row, column)` opens the **existing** `CellPeekUi`, so one
      dialog serves both previews (`CellPeekDialog` is rendered once at the root of the screen). The value is
      the displayed text (Copy puts what the user sees), the link is that cell's own, and the label is the
      worksheet's header or `Cell <letter>`.
    * The controller caches what it reads for the preview — `styles: WorkbookStyles?` and
      `sheetLinks: HashMap<sheetPath, Map<Long, CellLink>>` — beside the existing `sheetCells`, and
      `clearCellMetadata()` drops them on open, rescan and close, so cells from one workbook can never be
      formatted or linked with another's metadata. `ui/WorkbookCommentsScreen.WindowCell` is the tappable,
      underlined cell.
    * `core/catalog/WorkbookMapping` + `data/WorkbookMappingStore` persist the mapping **in effect** per
      workbook (SHA-256) in `files/mappings/workbook-mappings.json`, beside the profiles and the date columns:
      a stored profile name is applied as that profile, a manual mapping (or a deleted profile) is restored as
      a manual one, and *Detected* removes the entry. `WorkbookCommentsUi.persistableMapping`/`restoredMapping`
      map it in both directions; the controller writes it only from `applyMapping`, `saveProfile`,
      `selectProfile` and `deleteProfile`, never from a rebuild.
    * `Map<CatalogField, String?>.withField(field, header)` is the picker's single edit rule
      (`WorkbookCommentsController.mapField` uses it), so the Default order column is changed by exactly the
      same code as every other field. The Fields screen gives that column its own card with a bordered
      `MappingButton` (**Change**/**Choose column**, **Clear**, **Use detected**), driven by
      `WorkbookCommentsUi.detectedHeader`/`defaultOrderIsDetected`, and `HeaderPickerDialog` keys its rows by
      position so two columns sharing a header cannot break it.
  * **v2.4.0 final (rc.6) — Detected and a profile are views, and a profile is a per-worksheet snapshot:**
    * Three separate things, never one mutable mapping: **Detected** (`ColumnMappings.detectedProfile(worksheet)`,
      computed whenever it is needed and never stored), each **saved profile**
      (`ColumnMappingProfile.sheets: Map<worksheetKey, columns>` in `files/mappings/profiles.json`), and the
      **per-worksheet edits** applied on top of the selected view (`WorkbookCommentsUi.sheetMappings`, keyed by
      `SheetScope.keyOf(partPath, name)`).
    * `WorkbookCommentsUi.activeProfile` is which view is selected (null = Detected); `selectProfileView(name)` is
      the whole switch, setting the view and dropping the edits that belonged to the previous one, and it copies,
      merges and rewrites no profile. `profileOf`/`selectedProfile`/`isDetectedView` read it.
    * Resolution is one path: `activeColumnsFor(sheet)` = the edit applied to it → the selected profile's entry for
      **that** worksheet (`ColumnMappingProfile.columnsFor(key)`) → its detected headers; `baselineColumnsFor` is
      the same without the edit. `WorkbookCatalogBuilder.build(…, profile, sheetMappings)` applies exactly this per
      table. A profile with no entry for a worksheet (added later, or another workbook's) is not applied to it; a
      schema-1 profile (no `sheets` at all) still is, per worksheet, narrowed to the headers it really has.
    * `MappingEquality` stays the one rule for "do these mean the same thing" (blank = unassigned, headers
      normalized as `ColumnMappings.resolve` does, a field on one side only is a difference), and
      `isDetectedMapping = sameColumns(effectiveMappingColumns, detectedMappingColumns)` stays a statement about
      the mapping, not about a click. `applySheetMapping` compares the draft with `baselineColumnsFor(mappingSheet)`
      and stores an edit **only** when it differs: an unchanged mapping writes nothing and keeps the chip blue,
      while a real edit changes one worksheet.
    * `profileSnapshot(name)` builds what **Save profile** writes: one entry per worksheet — the inspected one from
      the draft, every other from the edit applied to it, the selected profile's entry, or its own detection. That
      is the inheritance rule, and it is why the worksheet on screen is never a template for the others. The new
      profile then becomes the selected view, so nothing is shown twice and no other profile is touched.
    * `ColumnMappingProfile` is schema **2** (`sheets` plus the optional workbook-wide `columns` that schema-1
      files carry); `ColumnMappingCodec` reads and writes both. `WorkbookMapping`/`WorkbookMappingCodec` are schema
      2 as well, storing the selected view (`profile`) beside the per-worksheet edits; a schema-1 file still
      decodes into `legacy` and is migrated by `restoredMapping(mapping, tables)` **per worksheet** (only the
      columns that worksheet really has). The controller restores it *after* the analysis is known
      (`restoreMapping()`), and a view whose profile has been deleted falls back to Detected.
  * **v2.4.0-rc.7 — the blank-row stop rule is reported, and the default range is honest.** The reader
    still ends a table at the first all-empty row (`CatalogueReader.fromCells`), because skipping blank rows
    could merge two unrelated blocks that share a sheet; what changed is that the consequence is now data:
    `CatalogueTable.truncation` (`CatalogueTruncation(blankRow, skippedRows, firstSkippedRow)`) counts the
    rows below the gap that carry data **in the table's own columns** (`truncationBelow`, bounded by the
    same `maxRecords` the reader uses), so a note in a far column is not a record. It is surfaced three
    ways: `ui/WorkbookBrowserPanels.CatalogueBrowser` prints one warning line for the scoped tables and
    `TableSheetHeader` repeats it under that sheet's header, and `HealthReportBuilder.structure` adds
    `structure:blank-row:<sheet>` (STRUCTURE / WARNING / MANUAL) naming the rows and the fix. `Config.DEFAULT_RANGE`
    is `A1:Z5000` (was `A1:B20`): `WorkbookImageExtractor.plan` filters the workbook's own anchors, so width
    costs nothing per empty cell, and `UiState.rangeText`/`Prefs.range` start there while a stored or typed
    range is never overwritten. `MainViewModel.findTopMatches` names the range in its empty-result message.
    Pinned by `CatalogueTruncationTest` (6) and `DefaultRangeTest` (3) and re-verified on the Pixel 8 AVD
    (see `BookCoverMatcher-QA/reports/v2.4.0-rc.7/emulator-test-report.md`).
* The five features are sub-tabs of `CommentsSection.INSIGHTS` (`InsightsTab.HEALTH`/`ANALYTICS`/`GALLERY`/
  `TIMELINE`/`FIELDS`) rendered by `ui/WorkbookInsightsPanels`, not new top-level destinations.
  A gallery card, a timeline entry and a finding with a record or an image open the row/cell through the
  existing `openSource`/`openSourceCell` path, so there is one source-navigation implementation.
* `OnlineSearchController` owns its own `StateFlow`; `MainViewModel.init` collects it into
  `UiState.online`. That mirror is required for the panel and the persisted switch to agree.
* `WishlistRepository` is single-threaded via a dedicated executor and writes `records.json` with a
  temp file + rename.

## Capture and workbook records

`CoverWorkspace.kt` provides the cover controls. All builds offer a **More → Workspace layout** preference for **Scan desk**, **Workbook first** and **Step by step**. `CameraController` runs the CameraX preview. Manual capture offers edge detection and a full-frame override. Auto-scan uses `AutoScanEngine` and waits for a detectable, stable cover and checks sharpness and lighting before capture. Scanning resumes when the cover changes. The Author screen resolves bundled badge artwork through `AuthorArtwork` when a refresh is unavailable.

`CoverReviewDialog` always reviews a gallery choice. Original preserves the photo. Straighten is available with detected corners. Adjust uses draggable corners or sliders and a crop preview. Only confirmation replaces the active cover.

`WorkbookRecordController` owns the draft, photo and save/export state. `WorkbookRecordWriter.inspect` finds visible worksheets with at least three named columns, a recognized title in a narrower table or a genuinely blank worksheet. A blank sheet gets starter headings. `WorkbookRecordEditor` displays the worksheet, proposed row number, column letters and headings. A recognized title is required, otherwise at least one text value is required.

Saving checks the source and appends text cells to a new workbook copy. An optional JPEG becomes a legacy note image at the cover, title or first column. The writer rejects unsafe targets, including signed or protected content, overlapping merges and occupied target rows. The app verifies the new row and any note association before importing and opening the copy. Export uses a separate destination. Replacing a linked original requires separate confirmation in the record form.

## Online providers

```
ProviderCatalog → active plugin groups → SearchRouting → CatalogueLookup
    Defaults       Open Library, Google Books, DLsite
    Opt-in         Melonbooks, Suruga-ya, Toranoana, E-Hentai, MyAnimeList via Jikan, Doujinshi.info
    Browser only   nhentai, Doujin no Mori
```

**Search → Online → Catalogue** accepts typed input without a cover. The user can choose a recognized line, edit it and tap **Search selected platforms**. The bundled marketplace and five groups start enabled on a fresh Plus install. The parent switch pauses its groups and preserves their choices. The online switch separately controls network access.

`OnlineSearchController.search` intersects active groups with the selected in-app platforms and the general-book preference. `CatalogueLookup.requestFor` then checks each provider's capabilities before any request.

| Input | Eligible destination |
|---|---|
| Title | Selected title providers. Suruga-ya needs a product link or ID. |
| ISBN | Open Library and Google Books |
| `author:` | Open Library, Google Books and E-Hentai |
| `circle:` | DLsite, Melonbooks, Toranoana and E-Hentai |
| RJ/BJ/VJ code or recognized DLsite product URL | DLsite receives the work ID |
| `mb:123`, `sy:501000001`, `tr:040031349232`, `mal:123` or a supported product URL | Only the selected provider for that product |
| nhentai or Doujin no Mori | Browser fallback only |
| Unrecognized URL | No catalogue request |

The controller distinguishes skipped, empty, blocked, rate-limited and failed requests. Successful providers can still supply results. A partial failure stays visible and the next explicit submission retries the search. Browser-only sources remain links. A blocked response never triggers attempts to get around the site's restrictions.

`PlatformPicker` keeps each checkbox separate from **Open ↗**. `ProviderLinks` builds the HTTPS target from the current field and the platform's own host and path. The controller runs eligible sources concurrently with a per-provider timeout. `CatalogueLookup.rank` de-duplicates by provider key or URL, orders matches by exact identifier and field similarity, then applies `SearchLimits`. The request cache also checks selection, query and limit. Provider fixtures exercise the response parsers offline.

## Reverse-image discovery

**Search → Online → Image** is provided by Reverse Image Discovery. **Search with Google Lens** uses Android `ACTION_SEND` targeted at the Google app. `CoverShareProvider` exposes the selected JPEG through a temporary read-only content URI. **Choose another image search app** uses the Android chooser. The receiving app displays its results. The user returns with one HTTPS source URL and an optional title through **Add a source link from results**. There is no automated readback from Google.

In Plus, Android can also send one `text/plain` page to `MainActivity` from Lens or a browser. The same review dialog handles a new launch and a running app. `SourceLink` accepts one HTTPS destination and rejects ambiguous text, credentials and nonstandard ports. **Paste page link** reads clipboard text only on a tap. **Add to review** adds a local candidate without loading the URL or starting OCR. Users can cancel, open the page themselves or choose **Use in record**.

**Send cover to SauceNAO** is a separate upload using the user's configured key. **IQDB in browser** lets the user submit an image there and paste the result back. The review list keeps provider scores and the user's decisions separate. Confirming a candidate does not modify a workbook. **Use in record** brings explicit metadata to the form. For a recognized product URL the selected adapter receives the item identifier or canonical product route. An E-Hentai gallery lookup includes the link token. Tracking parameters, form fields and cover images stay out of this request. **Use without lookup** skips the request and retains the current details.

The SauceNAO and IQDB implementation uses the following components.

```
core/online/reverse/            pure Kotlin, no socket, unit-tested
  ReverseImageSource            interface: id, displayName, priority, automation, timeoutMs,
                                searchPageUrl, readiness(), search(request)
  ReverseImageState             NOT_CONFIGURED READY SEARCHING SUCCESS NO_RESULTS TIMEOUT
                                RATE_LIMITED QUOTA_EXCEEDED UNAVAILABLE BLOCKED CANCELLED ERROR MANUAL_ONLY
  SauceNaoProtocol              documented request parts + response parser (+ quota, + state mapping)
  IqdbProtocol / IqdbResultParser   why automation is off + a parser for USER-supplied material
  MultipartForm                 the exact multipart body (the credential is a part, never a URL)
  ReverseImageSearchRunner      SauceNAO first, IQDB second, per-provider timeout, cancel, stale token
  ReverseImageAggregator        identity-based merge; keeps both providers' references and numbers

online/                          the only code with a socket
  SauceNaoReverseImageSource     POST multipart -> SauceNaoResponseParser -> ReverseImageOutcome
  IqdbReverseImageSource         MANUAL_ONLY: never posts; exposes the search page
  HttpJsonClient.postMultipart   transport for the one upload (no retries)

data/                            Android persistence
  SauceNaoKeyStore               Keystore AES-256-GCM via core/secret/AesGcmSecretBox
                                 (the cipher chooses the IV: the Keystore forbids a caller-supplied nonce)
  CandidateDecisionStore         one JSON decision log per wishlist profile
```

* **Ordering is data, not luck.** `ReverseImageProviders` fixes `saucenao = 1`, `iqdb = 2`, and the runner
  sorts by `priority`. The IQDB entry supplies a manual handoff only.
* **A provider that did nothing is a state, not a result.** `NOT_CONFIGURED`, `MANUAL_ONLY`, `BLOCKED`,
  `CANCELLED` and `UNAVAILABLE` short-circuit before any request (`ReverseImageState.searchedNothing`), so the
  UI can never present them as "nothing found".
* **Slow is not empty.** Each source declares its own budget (30 s SauceNAO, 90 s IQDB); the runner measures
  elapsed time with an injected clock and reports `TIMEOUT`, dropping the late rows.
* **No combined score exists** in the model. `ReverseImageCandidate` exposes `evidenceLine()` over each
  provider's own value; averaging two services' numbers is not representable.
* **Decisions are separate from data.** `CandidateReviews` (pure) + `CandidateDecisionStore` (profile-scoped)
  record confirm/reject; `CollectionStatus` keeps owned / catalogued / wanted independent, and
  `LocalProducts.of(CatalogEntry)` reads only mapped, present cells.
* **Dismissal is local and provider-aware.** A candidate card's rubbish bin calls
  `OnlineSearchController.dismissCandidate`, which edits only the two in-memory candidate lists — the decision log,
  workbook, wishlist and image cache are untouched. The edits themselves live in `CandidateLists`
  (`dismiss` / `patch` / `visible`), and `patch` returns **null** for a key that is no longer present, so a picture that
  arrives after a dismissal cannot re-insert the card. `ReverseCandidateUi.isDismissible` decides which cards get the
  control (any card a provider reported) and `dismissLabel` names the provider(s) whose evidence the tap removes.
* **Pictures are decoration, never evidence.** `DiscoveryCoverLoader` tries the provider's own result image first, then
  the result page's declared metadata (`og:image`, Twitter card, `image_src`) through `CoverImageExtractor`;
  `DiscoveryWebFetcher` validates every hop with `SafeImageUrl` (HTTPS only, public hosts only), caps page and image
  sizes, checks content types and decodes header-only. `ReverseCandidateUi.imageState` /
  `imageSource` carry the outcome, so a failed picture never changes a provider's state or invalidates a result.
* **Cache** is `core/online/BoundedImageCache`: byte budget, LRU, per-entry ceiling, refusals counted. Discovery image
  bytes use the same cache, keyed by image URL.

There is **no longer** a manual-listing module in `core/online`: v2.5.0-dev.3 removed `ManualCandidates` together
with the Online tab's duplicate "Listing Candidate" UI. Manual bookmarks belong to the Wishlist (`ItemDraft`,
`BookmarkForm`, `WishlistRepository`), which is unchanged.


## Saved-data invariants

* One reserved `Bookmarks` folder; idempotent creation.
* `SearchSession.folderId` identifies the owning folder; `SessionEntry` identifies a result inside a
  session; `Membership` identifies a direct item-in-folder relation.
* Workbook matches (`ItemKind.WORKBOOK_MATCH`) exist only as session entries. The repository rejects
  them from `addDrafts` and from `bookmark`.
* Removing a bookmark removes only the `Bookmarks` membership. Removing a folder membership removes
  only that membership. `prune()` deletes an item (and its thumbnail) only when no membership or
  session entry references it.
* Session result ordering is computed: bookmarked items first, then entry position. No write
  reorders other sessions.
* A result profile is renamed **in place** (`renameSession`): same id, same folder, same
  `SessionEntry` list. That is the profile counterpart of `renameFolder`, and the UI reuses the folder
  pencil, dialog and `commitRename` path (`RenameUi.kind` only chooses which repository call runs).
* `bookmarkExisting(itemId)` adds only the `Bookmarks` membership of an item that already exists, so a
  result inside a profile can be bookmarked with **no new item record and no changed profile entry**:
  the entry (`SessionEntry`) and the bookmark (`Membership`) are two references to one item, and
  `prune()` keeps the item while either exists.
* `records.json` version 3; v1/v2 migrations run once and retain the old v1 payload under `legacy`.
  Future versions are quarantined rather than overwritten.
## Batch operations

`BatchReport(requested, changed, skipped, failed, message)` is what a batch actually did; every
batch method in `WishlistRepository` reads the store once, mutates an in-memory `State`, then writes
**once** through the existing temp-file + rename path. A write failure returns `changed = 0, failed =
requested` and leaves the previous file untouched; scan thumbnails are deleted only after the new
file is in place, so a failed batch cannot orphan data.

| Method | Scope |
|---|---|
| `copyItemsToFolder` | adds a `Membership`; skips workbook rows, an existing membership and a reserved target |
| `moveItemsToFolder` | removes the source `Membership` and adds the target one; bookmarks and third folders untouched |
| `removeItemsFromFolder`, `deleteBookmarks` | remove exactly one membership each, then `prune()` |
| `copySessionEntries`, `moveSessionEntries`, `removeSessionEntries` | work on one session; workbook rows are never promoted or removed |
| `moveSessionsToFolder`, `copySessionsToFolder`, `deleteSessions` | a session keeps its entries; a copy shares the same items and does not copy the scan thumbnail |
| `copyFolders`, `deleteFolders` | a folder copy duplicates sessions (same items) and direct memberships; the reserved folder is refused |

Selection is UI state (`SelectionUi` in `BatchModels.kt`), never persisted. The rules live in
`SelectionLogic` (plain Kotlin, unit-tested): `toggle`, `selectAll`, `clear`, `reconcile`,
`canMove`/`canCopy`/`canDelete`, `noun`, `hint`. `MainViewModel` owns the state and reconciles it in
`publish()` against the rows that are actually visible, so a delete can never leave an action pointing
at an invisible row.

The UI entry points are explicit and repeated, not hidden: `SelectEntry` (a labelled button with a
checkbox glyph) sits in the header of every selectable list, and `onLongClick` on a row calls
`startSelectionWith(kind, id, container)` as a shortcut. `SelectionToolbar` shows the count, a one-line
explanation and Select all / Clear / Done; `BatchActionBar` repeats the count and offers Copy / Move /
Delete plus Done, and only draws the actions `SelectionLogic` allows. `runBatch` re-reads the library
after every batch so the screen cannot be ahead of the file.

`BatchOperationsTest` additionally pins the failure path: with `records.json` marked read-only, a batch
returns `changed = 0, failed = n` and a reload still shows the old data.

A selection only ever holds one kind, so the action bar can be derived from `selection.kind` with no
mixed-selection logic. Session results move **out** into a folder rather than into another session: a
`SearchSession` is the immutable record of one operation, and re-homing a result would rewrite that
record.

## Image status and OCR text

`OnlineSearchController.onCapture` stores a JPEG for the current cover. A changed cover cancels the previous job, invalidates the session, resets discovery and clears the OCR, query and catalogue state. Capturing, choosing a photo and enabling online access never start recognition or submit a query.

**Search → Online → Text** exposes two explicit actions. **Read on device** runs PaddleOCR (PP-OCRv6 Medium) through `RustOcrTextSource`. **Send to Google for text** uses Chrome Lens through `ChromeLensPyBridge` and `lens_bridge.py` after the user enables online services. Fresh installs default to PaddleOCR and online services off. Existing engine choices are retained. The recognized lines remain available to copy. The controller does not infer a title or launch a follow-up search.

## Offline matching

`CatalogBuilder` extracts and embeds workbook pictures inside the range; `CatalogIndex.rank` computes
cosine similarity against the captured embedding and returns `Config.TOP_MATCHES = 5`. The original
algorithm, model, range parsing and `.xlsm` support are unchanged from v2.1.0. Session saving is a
separate step in `WishlistRepository`; it cannot influence the ranking.

## Online pipeline

`OnlineSearchController` uses a session generation to invalidate late results. A pending Python call may finish after cancellation. `OcrResultParser` translates the Chrome Lens bridge response into text or a typed failure. PaddleOCR runs locally with online services disabled. See [request flow](ONLINE_SEARCH.md#1-request-flow) for the transfer boundaries.

## Navigation and state

`AppTab { HOME, SEARCH, WISHLIST, MORE, PLUGINS }` is held in `UiState`; `WishlistSection { FOLDERS, BOOKMARKS }`
and optional `folderDetail`/`sessionDetail` model the drill-down. Back handling closes the detail or
the bookmark form; it never deletes data. `Scaffold` + custom bottom bar avoids a navigation
dependency while keeping proper selected state and back behaviour.

Tab content is wrapped in `rememberSaveableStateHolder().SaveableStateProvider(ui.tab)` (**v2.3.1**).
A tab that leaves composition would otherwise discard its `rememberSaveable` values; the holder keeps
each tab's transient state (the `Bookmarks` filter text and sort, expanded cards, scroll position)
without moving any of it into `UiState`. Persisted state still belongs to the ViewModel only — the
`Bookmarks` drawer's open flag is `UiState.bookmarkPanelOpen` because it must survive a tab switch too.

`WorkbookCommentsScreen` (v2.3.0) is deliberately **not** an `AppTab`: it is a full-surface preview owned
by `UiState.comments.open`, opened from More with the staged workbook's hash, and its Back action closes
it. It therefore cannot change the selected destination, the camera or the matching state.

The source view (**v2.4.0-dev.1**) is an overlay inside that preview, not a screen of its own:
`WorkbookCommentsUi.source` is opened from an image, a comment or a catalogue row and closed with Back or
its own button, and it never touches `section`, `selectedSheet`, `imageSearch`, `imageFilter`,
`catalogueFilters`, `imageSort` or `selectedImages`. Because it is not an `AppTab` and not a dialog stack,
closing it returns to exactly the list the user left, and a workbook change (`open`/`reload`/`close`)
always resets it — the hash guard in `sourceBelongsTo` drops a late read.

## Testing

* `app/src/test`: **721** JVM tests. Repository/model/migration/workflow tests are in `LibraryTest.kt`;
  parsers/aggregator/cache in `OnlineSearchTest.kt`; legacy-comment parsing and its cache in
  `LegacyCommentScanTest.kt`, `LegacyCommentEdgeCaseTest.kt`, `CommentImageCacheTest.kt` and
  `WorkbookCommentsUiTest.kt`; the source-location mapping, worksheet identity and worksheet window in
  `SourceNavigationTest.kt`; the shared card text in `BookmarkPresentationTest.kt` and the bookmark form
  rules in `BookmarkFormTest.kt`; the v2.4.0-dev.2 catalog layer in `ColumnMappingTest.kt`,
  `ColumnMappingStoreTest.kt`, `WorkbookCatalogTest.kt`, `HealthReportTest.kt`,
  `CollectionAnalyticsTest.kt`, `CollectionTimelineTest.kt`, `GalleryViewTest.kt` and
  `WorkbookInsightsUiTest.kt` (87 tests, all against `CatalogFixtures` — no workbook file is staged);
  the v2.4.0-dev.3 column and date work in `WorksheetColumnsTest.kt` (7), `TimelineDatesTest.kt` (18),
  `TimelineDateUiTest.kt` (9) and `GalleryScrollTest.kt` (6), plus `SampleWorkbookColumnsTest.kt` (8), which
  runs through the production reader on `test_excel/doujin.xlsx` and is skipped when that 40 MB file is
  absent, exactly like `RealWorkbookIntegrationTest.kt`;
  the v2.4.0-dev.4 filters and scopes in `TimelineFilterTest.kt` (10), `SheetScopeTest.kt` (5),
  `ScopedReportsTest.kt` (8), `InsightsFilterUiTest.kt` (11) and `InsightsOrderTest.kt` (3);
  the v2.4.0 work in `GallerySheetFilterTest.kt` (11: the four selection modes, the composition with every
  gallery filter and the search, sorting, stale keys, workbook replacement and the scroll key),
  `CatalogueNumberFormatTest.kt` (11: both date systems, date-time, percentages, decimal measurements,
  ordinary numbers and the code classifier) and `CatalogueFormattingWorkbookTest.kt` (4: a real OOXML package
  with a `styles.xml`, read end to end), and `CollectionTimelineTest.kt` (15, the 1904 date system included);
  `DefaultOrderTest.kt` (10: the mapping, numeric/text/blank ordering, both date meanings, both directions,
  the fallback without a mapping and the value type) and `InsightsViewPersistenceTest.kt` (8: codec, store and
  the state in both directions, stale keys included);
  the latest round in `SheetLinksTest.kt` (7: external/internal links, ranges, missing relationships,
  odd destinations, and a real package end to end), `RescanStateTest.kt` (4: a rescan keeps every choice,
  rebuilds in place, and settles its busy state) and `CellPeekAndMappingTest.kt` (5: the cell dialog's
  identity, value and link, and the precedence of a manual mapping);
  the final round in `SourceWindowFormattingTest.kt` (14: a real package with its own `styles.xml` and
  hyperlinks — the same cell reading identically in the table and the window, dates, percentages, currency and
  `General` cells, links attached to their own cells, blank cells, the original row/column identity of a
  nearby row, a header carried outside the window, and the dialog's value, label, link and silence for a cell
  the window does not draw), `MappingPersistenceTest.kt` (13: both codecs' tolerance, the selected view beside
  the per-worksheet edits, the store, `persistableMapping`/`restoredMapping` for an edit and for a deleted
  profile, an entry that means the selected view, both migrations, the `withField` edit rule and
  `detectedHeader`/`defaultOrderIsDetected`), plus the real workbook's table-versus-window check in
  `SampleWorkbookColumnsTest.kt`;
  the mapping and profile-view fixes in `DetectedStatusTest.kt` (14: the whole status matrix — applied unchanged,
  equivalent objects, changed assignments, restored assignments, cleared fields, blanks, per-worksheet status,
  navigation, restored state, and semantic equality including empty values), `WorksheetMappingIsolationTest.kt`
  (11: three worksheets with different header rows, saving while each of them is inspected, the inheritance of
  untouched worksheets, an empty value that must not unmap a sibling, deriving a profile from a profile,
  isolation through the catalog and a profile that knows none of these worksheets) and
  `ProfileViewSwitchingTest.kt` (7: Detected → profile → Detected → profile, two profiles in turn, the draft
  following the view, an unknown profile name, no profile changed by any switch, an applied edit not leaking into
  a profile and being dropped with the view, and an unsaved draft never written into a profile);
  the existing offline pipeline tests remain.
  Seven tests are opt-in: four live catalogue checks (`-DonlineCheck=1`) and the three real-workbook tests.
* `app/src/androidTest`: three tests on a device/emulator:
  * real OCR through Chaquopy on a bundled cover (`OcrDeviceTest`);
  * real catalogue sources;
  * `OnlineSearchController` search → merged `CatalogueUi.Found`.
## Native OCR core

`OcrEngineChoice` resolves saved preferences. `rust` selects PaddleOCR and `python` selects Chrome Lens. `OcrEngines` dispatches to the selected implementation. `RustOcrTextSource` uses `PpocrModels`, `NativeOcr` and the JNI implementation in `native/ocr` for local PP-OCRv6 detection and recognition. `tools/lens_bridge_check.py` checks the separate Chrome Lens envelope and input conversion offline.

### Historical core bring-up (v2.5.0-dev.5)

The initial Rust crate tested CTC decoding, quad ordering and affine crops before the Android integration. The original prompt and test report are retained in `docs/history/android/v2.5.0-dev.5/release/`.

## OneDrive (v2.6.0)

The OneDrive feature is built as a layer *beside* the offline app, never underneath it. The rule that shapes
every decision: **a saved workbook is a file on the device, and no remote code path may be able to make it
unavailable.**

### Boundaries and components

| Component | Package | Responsibility |
|---|---|---|
| `ConnectivityMonitor` / `UsableNetwork` | `core/net` | The single answer to "may a remote operation start?". `isOnline` (flow) for screens, `isUsableNow()` (fresh query) for a preflight. "Online" = a validated default network with `INTERNET`; it is *not* a claim that OneDrive is reachable. |
| `RemoteWorkbookSource` | `core/remote` | Read-only remote abstraction: `listFolder`, `probe`, `download`. No upload/move/delete member exists. |
| `GraphWorkbookSource` | `data/onedrive` | The Graph implementation: URL choice, page-token validation, JSON parsing, filtering to `.xlsx`/`.xlsm`. |
| `GraphHttp` / `GraphFailures` | `data/onedrive` | The only socket to Microsoft. Attaches the bearer token **after** `GraphUrls.isTrustedApi` accepts the URL; follows the content 302 **without** the token; maps every status and `IOException` to a `RemoteFailure` (pure, unit-tested). |
| `AccessTokenSource` / `OneDriveAuth` / `MsalOneDriveAuth` | `core/remote`, `data/onedrive` | MSAL owns the token cache and renewal. The Graph layer depends on the *token* only; reading an account label, signing in and signing out live behind the wider interface that only the UI uses. |
| `OneDriveSession` | `data/onedrive` | The import flow's decisions: preflight → list → download → validate → commit into `WorkbookLibrary`. |
| `OneDriveUpdateSession` | `data/onedrive` | The explicit check and update: probe → compare → (after consent) download → validate → `replaceFrom`. |
| `SafeWorkbookDownload` / `WorkbookDownloadValidator` | `data/onedrive` | Streams to `<itemId>.part`, validates (extension, ZIP signature, OOXML parts), deletes the temporary file on every failure path. |
| `WorkbookLibrary` | `data` | The device's own store: `library.json` (schema 2) + `<id>.<xlsx\|xlsm>` copies + `replaceFrom` for verified replacements. |
| `MainViewModel` | root | Owns immutable `UiState` (`oneDrive`, `remoteUpdate`), one coroutine per flow and a sequence counter per flow. The UI can only call it; it cannot reach Graph, MSAL or a file. |

### Invariants (asserted where they can break)

1. **Offline-first is structural.** `WorkbookLibrary` cannot hold a `ConnectivityMonitor` or any auth object
   (reflection guards in `LocalWorkbookOperationsTest` / `OneDriveIntegrationInvariantsTest`), so no local
   operation can consult the network.
2. **Opening a saved OneDrive workbook touches nothing remote.** The open path is `library.byId` →
   `library.fileOf` → parse, with zero Graph calls (asserted).
3. **Only an explicit action may reach the network.** Constructing the sessions sends nothing (asserted); the
   UI has exactly two triggers — *From OneDrive* and *Rescan*.
4. **The token never leaves a trusted Graph API URL.** Untrusted URLs are refused before a connection exists;
   the pre-authenticated download URL is opened with no credentials at all.
5. **A failed remote operation leaves a usable workbook**, and **no failure advances** `syncedAt`/`etag`/
   `ctag` (only `checkedAt` moves on a real check).
6. **A replacement is validated before it becomes active**, and the workbook is then re-opened under the
   **new** SHA-256 (`comments.open(...)`), never `reload()` on changed bytes.
7. **Stale results cannot win.** Each flow has a sequence number: a superseded or cancelled coroutine cannot
   write state or install bytes, and `settled()` clears the in-flight flags in every `finally`.
8. **Sign-out cannot damage data.** It touches `UiState` and MSAL only.
9. **The browser handoff is a manifest invariant, not a detail.** `AndroidManifest.xml` declares
   `com.microsoft.identity.client.BrowserTabActivity` with `${azureRedirectScheme}`, `${azureRedirectHost}` and
   `${azureRedirectPath}`, and that path placeholder is the **percent-decoded** signature hash. Android compares
   a filter's literal `android:path` with the decoded `Uri.getPath()`, so Azure's encoded hash (`…%2B…%3D`) in
   the filter matches nothing: the browser then has no activity to hand the response to and sits on a blank page
   while the app never resumes (v2.6.0-dev.1 crash-fix-3). `MsalRedirectPath` is the written rule,
   `MsalRedirectPathTest` pins it, `app/build.gradle.kts` implements the same three lines, and `redirect_uri`
   is still handed to MSAL exactly as Azure registered it.

### Error classification and retry policy

Two pure objects, both unit-tested: `RemoteFailure` (14 categories with one sentence each) and
`RemoteNotices` (the same failure worded for the context — import, check or download).
`RemoteFailure.isRetryable()` decides every Retry affordance: **true** for `Offline`, `Timeout`, `Unstable`,
`Throttled`, `ServerError`, `UnexpectedResponse`; **false** for `AuthRequired`, `AuthExpired`, `NotFound`,
`NoStorage`, `InvalidWorkbook`, `BadRequest`, `NotConfigured`, `PermissionDenied`, `SignInRejected`.
**Nothing is retried automatically** — no loop, no backoff, no queue — and `Retry-After` is communicated to
the user, not enforced as a cool-down.

**Only a transport failure may name the network** (v2.6.0-dev.1 crash-fix-4). `Offline` and `Unstable` are the
two categories that describe connectivity; everything else — a rejected sign-in (`SignInRejected`), a declined
permission (`PermissionDenied`), a response the app cannot read (`UnexpectedResponse`), a throttled or failing
service — keeps its own sentence and never says "try again when you are back online". The MSAL layer classifies
`MsalUserCancelException`, `MsalDeclinedScopeException`, `MsalUiRequiredException`, `MsalClientException`
(with `DEVICE_NETWORK_NOT_AVAILABLE` as the only network code) and `MsalServiceException` through
`MsalFailureRules`, and a failed interactive sign-in is returned as `AuthState.Failed` so the reason reaches the
UI instead of being flattened to "cancelled". The interactive sign-in also runs the same connectivity preflight
as the listing, so a sign-in can no longer open a browser onto an unreachable page and wait for a callback that
will never come.

**Diagnosis without leaking (v2.6.0-dev.1 crash-fix-5).** `RemoteDiagnostics` writes one line per operation to
logcat under the tag `OneDrive`: stage (`signIn`, `token`, `list`, `probe`, `download`), HTTP status, Graph's own
`error.code`, Microsoft's `request-id` and the classified failure. The endpoint path is templated
(`/items/{id}/children`) and the query string is dropped, because it carries `$select`, page tokens and — on the
content endpoint — a pre-authenticated storage URL. No header, token, response body, account, folder or workbook
name is recorded; the error body is read only up to 8 KiB and only for `code`/`request-id`. The sink is a
no-op by default, so JVM tests stay silent and `RemoteDiagnosticsTest` can assert exactly what a line may and may
not contain.

The interactive sign-in is **bounded**: `MsalOneDriveAuth.INTERACTIVE_SIGN_IN_WINDOW_MS` (five minutes) is the
backstop for a browser that never redirects back — a case that used to leave the panel spinning forever, since
MSAL only ever answers through `BrowserTabActivity`. Closing the panel cancels the wait at once, and the timeout
reports `RemoteFailure.SignInNotCompleted` ("sign-in did not finish…"), never a connectivity claim.

**Silent token acquisition has an exact shape (v2.6.0-dev.1 crash-fix-6).** MSAL 8.6.0's synchronous
`acquireTokenSilent(parameters)` refuses a caller-supplied callback — `acquireTokenSilentInternal` throws
`IllegalArgumentException("Do not provide callback for synchronous methods")` and installs its own — and
`validateAcquireTokenSilentParameters` requires a non-null authority, which `forAccount(...)` does not set. The
call is therefore `.forAccount(account).fromAuthority(account.authority).withScopes(scopes).build()`. Getting
either wrong throws a plain `IllegalArgumentException` on every attempt, which is not an `MsalException` and so
lands in `AuthFailure.UNKNOWN`; that now maps to `RemoteFailure.AuthUnexpected`, because "I do not know what
happened" must never be reported as a lost connection. This is the defect that made every folder listing fail
while sign-in looked successful, and it is why the trace records `code=` and `detail=` (the thrower's type and
top frames) alongside the classified failure.



### Replacement and rollback (`WorkbookLibrary.replaceFrom`)

1. Copy the new bytes to `<file>.replacing` and hash them first — a failure here changes nothing.
2. Same hash as the saved copy → only the remote metadata moves (`SameContent`), the file is not rewritten.
3. Copy the current file to `<file>.previous`.
4. One `ATOMIC_MOVE` inside the library directory replaces the target (the target is never missing).
5. One atomic `writeAll` records the new hash, size and version and clears the parse counts; if it fails the
   backup is restored, so the index and the file cannot disagree.
6. Delete the backup; the `.part` is deleted by the caller in a `finally`.

### Persistence limitations (documented, not fixed — see `docs/history/android/v2.6.0-dev.1/release/reports/v2.6.0-dev.1-ag.md` §24.10)

* **A** — a process death between the swap (4) and the index write (5) leaves the file newer than the
  metadata. The workbook still opens, but it is parsed and cached under the **old** SHA-256 until a later
  replacement rewrites the entry; the next Rescan + Update heals it. A plain Rescan does not rewrite it.
* **B** — an orphaned workbook file (index lost or quarantined) cannot be re-imported: `import` refuses the
  name it finds on disk ("A workbook with this identity already exists."). The bytes survive; the entry does
  not.
* **C** — a listed entry whose file is missing answers `AlreadySaved` when the same file is re-imported, so
  ordinary re-import cannot restore it.
* **D** — nothing sweeps `.part` / `.previous` / `.replacing` at startup. They are invisible to the library
  (not listed, not counted) but they occupy storage. **Do not delete a `.previous` file blindly**: it can be
  the only surviving copy.
* **E** — no `fsync` is issued, so the ordering above relies on the filesystem's own journalling; an atomic
  rename is not by itself a durability guarantee across a power loss.
* **Recovery guard (Phase 7, hardened in Phase 9):** if the target file is gone but `<file>.previous` survives,
  `replaceFrom` restores the backup **before** any cleanup, so a recovery attempt can no longer delete the only
  copy. If that restore itself fails, the backup is left untouched and the replacement is refused (the caller
  gets `ReplaceResult.Rejected`), because the backup is then the last surviving copy. This guard does not
  resolve A–E.

## Known architectural limits

* The Python interpreter is process-wide and a running Lens call cannot be preempted (only its
  answer can be discarded).
* Workbooks sharing a cell share a workbook-item identity; documented limitation of `wb:<cell>`.
* DLsite listings can include a displayed price. Stock is unavailable.
* The source view is a window (six rows of context, every column the worksheet uses up to a hard bound), not
  a spreadsheet renderer: a location outside it is reached by opening that location, not by scrolling.
* The health report, analytics and timelines analyse **one workbook** at a time and only what the parser can
  see. There is no cross-workbook aggregate and no month-level timeline grouping; the timeline groups by year,
  and Published/Acquired exist only when the user assigned a column to each of them.
* Formatted dates and percentages are a **display** layer: `CatalogueRecord.values` keeps the stored text, and
  the CSV export and the canonical catalog read that. The source window shows the stored cell, because it is
  a view of the worksheet part rather than of the display layer.
* A mapping profile stores header names, so a *renamed* column is reported as `HEADER_MISSING` rather than
  re-matched by position. That is deliberate: a wrong guess is worse than an unmapped field.
* No database was introduced: the single JSON store keeps backup/migration simple and is adequate
  for the app's data volume; it is not intended for concurrent writers.
* **OneDrive has no background sync job.** Opening a linked workbook may check availability. Browsing, rescanning and confirming a record update are separate actions.
* **The MSAL/sign-in layer cannot be exercised on the desktop JVM.** `MainViewModel`, the MSAL wrapper and the
  Compose screens are covered by inspection and by the pure/session-level tests around them, not by executed
  tests; the instrumented test sources compile but have not been run (no device in this environment).
* **One transitive Microsoft artifact (`display-mask:0.3.0`) has no established licence** and is packaged;
  see `THIRD_PARTY_NOTICES.md` §1.1. It is a release blocker, not a documentation gap.


## Record changes

For a declared Excel Table, the writer checks the table column names against the worksheet headers before extending the range into an empty next row. Content below that row is preserved. The form prioritizes matching title, author and circle headers. Supported calculated year and star-rating columns are read-only.

Catalogue cards and table rows pass a sheet name and zero-based row to the same editor as the form’s row picker. Before changing text, the writer checks the source digest and original row. The review precedes a local copy, an Android document update or a direct cloud update. `CloudRecordSync` fixes the provider, account and item at form open. `CloudRecordWriter` checks the prior content and entity tag, sends a conditional upload and verifies the returned file contents. A confirmed receipt lets the library replace the saved bytes under the same ID. There is no retry on ambiguous results. Personal Microsoft accounts use a separate AppAuth grant with Files.ReadWrite and User.Read, validated by Graph identity. Concurrent edits during a Graph upload remain a risk. Unchanged columns and unrelated parts remain intact. Modifying formulas, protected content and unsupported cell types is refused.

## Google Drive import

Home and Saved workbooks offer two explicit routes. Google Picker requests only `drive.file` from Google Play services. The request excludes previously granted scopes. New selections use consent and the picker trigger, with one Excel file accepted. A check authorizes the known ID, rejects a different ID and never lists the account. The marker `picker:file` distinguishes per-file links from legacy account identifiers. Grants live only in memory for the current operation or an explicitly chosen scan session of up to ten minutes. `SelectedDriveFile` checks metadata and reuses a matching saved version, or validates and opens another local copy. Only an explicit update in the record form can send a revised workbook.

**Choose file** on Home and **Google Drive → Open Android Files** use Android’s document picker. Both request persistent read and write access to one Excel document where supported. The document provider controls which permissions it grants. Google Picker uses a separate per-file authorization. AppAuth is used only for personal OneDrive.

`DocumentRecordSync` offers **Review original file update** only for a linked Excel document with persisted read and write access and a provider that reports a writable, complete document. It checks the saved binding, document identity, version and content digest before truncating and rewriting that exact URI. It reads the provider’s bytes back before accepting a new local version. The Storage Access Framework does not offer an atomic conditional replacement. A failed write can leave incomplete data, and a successful readback cannot establish that a remote service has synced it. There is no automatic retry or rollback. Saving a separate copy remains available.

`LocalWorkbookSource` requests persistent read and write access for the chosen URI where supported and can retain read-only access when necessary. `LocalOrigin` records the URI, display location and permission status. Explicit **Check source** and **Rescan** actions read the retained URI and compare the stream’s SHA-256 digest with the saved workbook. If it differs, the user can import the validated file as a separate copy. The existing entry keeps its contents. The offline copy remains usable if the provider is unavailable or the grant is revoked. Unused grants are released when entries are removed or relinked.

Existing `GOOGLE_DRIVE` entries keep their local copies. Re-linking through the Android picker checks byte identity with the saved workbook before binding the new document URI. Cancellation, loss of access or different content leaves the saved workbook intact. A changed workbook can be imported separately.

## Dev.2 native and diagnostics readiness follow-up

CameraX 1.4.2 and ONNX Runtime 1.23.2 supply aligned native binaries. The Rust OCR bridge retains ONNX API 20 and is rebuilt with explicit 16 KB max/common linker-page flags. `tools/verify-native-pages.py` recursively scans ELF LOAD/RELRO layout, including nested Chaquopy `.imy` archives; ZIP alignment and device inference are separate checks. `tools/build-python-native.py` rebuilds FreeType 2.9.1 and libjpeg-turbo 2.1.5 for both shipped ABIs. Reviewed, hash-manifested wheels live in `vendor/python-wheels`; `verifyPythonNativeWheels` runs before pip installation. `app/requirements-android.txt` pins the 21 Python packages to avoid silent transitive upgrades between audit and release.

The unlicensed display-mask compile stub is excluded from MSAL. common 25.0.0 catches Throwable around hinge discovery; `MsalDependencyDeviceTest` deliberately exercises its missing-class fallback. Recheck this on any MSAL/common upgrade, rather than assuming the behavior persists. NativeDependencyDeviceTest covers Java ONNX inference, camera JNI loading, Pillow JPEG decoding and font rendering; existing NativeOcrDeviceTest covers the Rust OCR pipeline. Camera JNI loading is not camera-capture verification.

OCR diagnostics omit exception messages, causes and Python tracebacks. Discovery-image diagnostics omit candidate URL fragments and exception messages. MSAL PII and Logcat logging are explicitly disabled before client creation. This does not certify all SDK/server diagnostics. Provider configuration and routes remain unchanged by owner instruction; provider suitability and Google SDK/GPL distribution rights remain separate stable-release gates.


### Local dev.2 OneDrive download recovery (2026-11-13)

`GraphHttp.download` accepts direct binary HTTP 200 as well as the existing validated HTTPS redirect. Content requests use `Accept: */*`; metadata requests retain JSON negotiation. On a content/storage HTTP 401 or 403 it requests fresh `id,@microsoft.graph.downloadUrl` metadata once and follows the validated storage URL without the Graph bearer token. This recovery happens before any output bytes are written. The ordinary successful path has no added metadata request. Genuine metadata authentication errors remain authentication failures; repeated storage rejection or unavailable/unsafe download metadata returns retryable `DownloadUnavailable`, preserving the signed-in UI. This is bounded recovery, not evidence of a particular Microsoft service incident or a successful live Vivo download.

An injected `HttpURLConnection` factory permits deterministic transport-sequence tests without credentials. Metadata diagnostics redact terminal item IDs as well as IDs followed by child paths; temporary download URLs are not logged. Existing `SafeWorkbookDownload` validation and atomic library commit remain responsible for admitting bytes. No new SDK, permission, endpoint version, or client secret is introduced. See `docs/integrations/ONEDRIVE_SETUP.md`.


### Second personal OneDrive compatibility attempt (2026-11-13)

`PersonalDownloadAuth` narrowly permits a URL-scoped capability-header retry after 401 on the exact HTTPS personal-content host. `GraphHttp.openStorage` strips Authorization at every explicit redirect and bounds the chain; it never sends the account Graph token to storage. See ONEDRIVE_SETUP.md for the experimental evidence and validation boundary. The previous section's credential-free description refers to Graph credentials and the initial storage request; this follow-up adds the separately scoped URL capability only after rejection. This remains unverified against the owner's live failing download.


## Workbook source UI architecture

For personal OneDrive, BrowserAuthSession resolves a minimal profile after token exchange with existing scopes, keeps tokens in memory, and exposes a generation-guarded SourceAccount. WorkbookLibrary adds optional RemoteOrigin accountKey/accountLabel and LocalOrigin document URI/location/retained-access fields; old entries keep unknown provenance. Library read/modify/write methods are synchronized. Direct account access uses the grants described above.

MainViewModel tracks openWorkbookId separately from the scanning source. Both import-result actions validate the saved file, select it and open the viewer. On Home, **Choose file** and **Open Android Files** share the selected-document import path. Source checks use a per-entry job plus global/session generations; account matching gates remote rescan and replacement. Download sessions reject results after a session change and preserve duplicate provenance. Source availability is independent of the saved file, source binding and sign-in state. RemoteState.Deleted requires an affirmative trash/tombstone; Missing/404 stays ambiguous. LocalWorkbookSource retains permissions for the selected document where supported, records a truthful provider/device location, and releases unused grants on replacement/removal.

WorkbookSourceInfo is shared by library cards and viewer, with expandable complete labels/locations and explicit legacy-account confirmation/local re-link actions. Opening a saved entry checks only its own source metadata asynchronously; no library-wide sync or remote write occurs. Privacy revision 2026-11-14.1 documents the additional local source metadata. The existing AppAuth publication and device-validation gates remain independent.
