<p align="center"><img src="../../branding/bookcovermatcher-plus.svg" width="44" height="44" alt="BCM Plus open book"></p>

<h1 align="center">BCM Plus user guide</h1>

<p align="center"><a href="../../README.md">BCM Plus</a> · <a href="../README.md">Guides</a> · <a href="../STATUS.md">Release guide</a> · <a href="../VERSIONS.md">Versions</a></p>

<details>
<summary>On this page</summary>

- [Display](#display)
- [Home](#home)
- [Search](#search)
- [Wishlist](#wishlist)
- [More](#more)
- [Workbook comments & images](#workbook-comments--images)
- [Google Drive file selection](#google-drive-file-selection)
- [OneDrive (v2.6.0)](#onedrive-v260)
- [Three bookmark workflows](#three-bookmark-workflows)
- [Data and privacy](#data-and-privacy)
- [Troubleshooting](#troubleshooting)
- [Workbook source details](#workbook-source-details)
- [App Website (v2.7.0)](#app-website-v270)
- [Plugins](#plugins)

</details>

BCM matches captured or selected covers against the pictures in an Excel workbook. For installation, see the [installation guide](INSTALL.md).

[Follow the BCM Plus first match guide](BCM_PLUS.md) for phone and landscape setup. [Compare editions](DISTRIBUTION_VARIANTS.md#what-each-edition-contains) before switching builds.

<p align="center"><a href="../ui/setup-dark.png"><img src="../ui/setup-dark.png" width="640" alt="BCM Plus on Android with the model setup screen open"></a></p>

<p align="center"><em>BCM Plus · Android v3 setup on a wide display</em></p>

## Display

Open **More → Display** in BCM or BCM Plus. Under **Appearance**, choose **Follow system** (the default), **Light**, or **Dark**. The color settings below work with all three choices.

- **Sophie palette** is the default. It uses the rose, peach and cream colors from Polo’s Atelier.
- **Use phone colors** uses Android’s system palette on Android 12 and newer. For example, you can follow the phone’s colors while keeping BCM in Light mode. Turn the switch off to return to the last manual palette.
- **Custom palette** lets you move the **Accent hue** slider or enter a six-digit hex color such as `#287C85` and tap **Apply**. BCM takes the hue from that color and generates matching accents, surfaces and text for both appearances. Select **Sophie palette** to restore the website colors.

Changes take effect immediately and are remembered on this device. The scanner controls use the selected palette. The live camera image keeps its original colors.

With **Custom palette** selected, the open-book logo on Home and the full-color icon on your phone use your chosen accent hue. Selecting **Sophie palette** restores the original rose artwork. The logo on Home follows BCM’s **Appearance** setting. The launcher icon follows the phone’s light or dark setting.

Return to your home screen to see the icon. Some launchers take a moment to refresh. If your launcher uses **Themed icons**, it applies its own colors to the monochrome book. Turn off **Themed icons** in your launcher settings to see the full-color artwork.

## Home

**Start with the original.** Tap **Choose file** or **Google Drive → Open Android Files**. Both open the same picker and request the same access to one document. In the side menu choose the Drive account and open your Excel workbook. Look for **Original file linked** before your first scan. If the card says **Copy only**, tap **Switch workbook** and choose a writable file. **Saved** reopens a previous selection. For personal Microsoft accounts, use **OneDrive → Sign in with Microsoft**.

Choose a cover, a workbook or both. Taking a photo or picking one leaves it on the device. Reading text and looking up a book are separate actions.

* **Camera** opens the preview. Fit all four corners in the frame and tap the cover to focus. Choose **Find edges** for perspective correction when the app detects the cover, or **Full frame** to keep the whole frame. Tap **Scan Book Cover**. Use **Rescan** to replace the cover.
* For hands-free capture, turn on **Auto-scan** and hold still. Watch **Sharp**, **Light** and **Steady**. After capture, change the cover before scanning the next one. **Restart camera** reopens the preview.
* **Choose image** opens the photo picker. In **Check cover edges**, choose **Original** → **Use original** to keep the photo. When the app finds corners, **Straighten** previews the corrected image. Use **Adjust** to drag the corners or **Use sliders** to position them, then **Preview crop** → **Use crop**. **Cancel** keeps your previous cover.

In every build, **More → Workspace layout** offers **Scan desk**, **Workbook first** and **Step by step**. Workbook first keeps file actions available on other screens. In Step by step, tap **Continue to workbook** after capture. On Search, tap **Change** to pick another task. Tablets use a side rail or a permanent navigation drawer.

### Add a record to a workbook

1. Under **Choose a workbook** or **Switch workbook**, tap **Choose file** to link a document, **Google Drive** for [Drive options](#google-drive-file-selection) or **Saved** to reopen an imported workbook. Tap **Add record** here or in **Workbook comments & images**.
2. Choose a visible worksheet. Check the proposed row number. The form shows the Excel column letters and your own headings. Use a header row with at least three named columns, or a recognizable title heading for a narrower sheet. A completely blank worksheet gets starter headings.
3. Enter the details. Fill the required title when shown. Otherwise enter at least one value. Values are saved as text. Review the cover and the cell where the photo will be attached as a note. Use **Choose photo**, **Change photo** or **Remove cover** as needed.
4. For a linked workbook, choose **Review original file update** or the button naming the cloud provider, check the proposed row and confirm. To keep a separate workbook instead, tap **Save a separate copy** or **Save a copy and open**. Only the selected sheet receives a row in that copy. If you have edits on another sheet, review the warning before discarding them. BCM verifies the row, saves the new workbook in **Saved workbooks** and selects that copy for matching. The original file and any cloud source stay unchanged. To take the updated file elsewhere, use **Export copy** in the saved workbook viewer.

**Adding a row to an Excel Table**

Use an Excel Table whose column names match the worksheet headers. BCM shows matching **Title**, **Author** and **Circle** fields first. Check the worksheet and proposed row before saving. BCM adds the record to the first empty row across the table columns. It leaves cells farther down the sheet in place.

If there is data directly below the table, **Keep existing cells in place** lists the cell addresses, values and proposed row for your record. BCM can include up to eight consecutive rows with at most 32 plain cells in total. Check **Include these rows in the table** only if all the listed values belong in the catalogue. This approval is required to expand the table across those rows. No cells move, but sorting, filters and table formulas can now include them. If the rows belong elsewhere, make space in Excel first.

The supported calculated year and star-rating fields are read-only. Edit their source values instead. BCM blocks expansion across conflicts such as merged cells, links, notes, formulas or hidden rows. If you cannot add a row, also check for mismatched headers, sheet protection or a signed workbook. If the source changed while you were editing, reopen it and check the destination again.

With a workbook selected, you can also use **Use in record** on a catalogue result or an image source. Review any prefilled title, author, circle and link before saving.

### Update a linked catalogue

**Start with your usual Google Drive workbook.**

1. On Home, choose **Switch workbook → Saved** or **Choose a workbook → Saved**. Check the filename, date, size and **Google Drive · Google Picker** label. If the original is missing, open it with **Google Drive → Google Picker**.
2. In **Workbook comments & images**, find that copy and choose **Source details → Check source with Google Picker**. Choose the account that owns the file. Look for **Up to date with Drive**. If Drive has a newer version, BCM imports a separate copy. Open that version on Home.
3. With the correct copy open on Home, turn on **Open on launch**. On a fresh start from the app icon, check the filename and provider. BCM verifies the saved copy locally. Repeat the source check after edits on other devices.

A pin adds a shortcut. Only **Open on launch** selects a workbook automatically. Choose the setting again after replacing or re-linking a copy.

**Complete a long form.** With six or more editable columns, **Unfilled** shows the fields that were blank when you tapped it. Your typing stays visible and the title stays available. **All fields** restores the full form. The field letters show the destination columns, even when the title, author and circle appear first. Calculated columns stay read-only.

**Choose the right copy.** Check the source, saved date and file size in **Saved workbooks**. Give similar copies distinct names and confirm the name again in Review. Google Picker does not provide a folder path.

**If a save cannot be confirmed.** The original might already include your change. BCM stops additional updates from that draft and tries to keep your revised file in **Saved workbooks**. Follow the name in the warning, such as **Recovered revision.xlsm**. This copy has no link to the original. If the warning says the copy could not be saved, choose **Save a separate copy** before closing the form. Open the original through its provider and check the row before trying again. BCM does not retry the upload automatically.

**Check without submitting.** In the form, tap **Review Google Drive update**. BCM checks the local workbook in memory. Stop at **Update Google Drive?** and check the filename, worksheet, proposed row and values. Leave **Include these rows in the table** unchecked if it appears. The **Update Google Drive** button starts the actual update. To leave without saving, choose **Keep editing**, then **Cancel** and discard the draft. **Clear cover and results** leaves the workbook open.

If review flags a hidden row or column, a protected formula or an ambiguous table, resolve the issue in Excel and reopen the workbook.

**Save a record when ready**

1. Open one .xlsx or .xlsm file with **Google Drive → Open Android Files**, **OneDrive** or **Google Drive → Google Picker**. In Android Files, use the side menu to choose Drive, OneDrive if listed, or a local folder. Select the actual original. Picking a download links only that download. Export Google Sheets to Excel first.
2. Tap **Choose image** or scan a cover. Choose **Search with Google Lens** and tap the matching product button. **See all** lists additional matches. With a workbook ready, an exact product link opens the form. BCM uses a selected catalogue when available and otherwise keeps the link for manual entry. Other links remain available through **Use in record**.
3. Complete the empty fields and check suggested values. **Edit existing** lets you select a row and **Fill empty fields** can copy suggested details into blanks. Compare the row, worksheet, cover and file before saving.
4. Choose **Review Google Drive update**, **Review OneDrive update** or **Review original file update**. Check the file, worksheet, row and changes. Confirm the **Update** button naming your destination to replace the whole workbook, including its other sheets. In dev.12, **View saved row** opens the new row. Choose **Choose next image** for a saved photo or **Scan next cover** for the camera. Both continue on the verified worksheet only after the update succeeds. For repeated adds, BCM can reuse this workbook’s cloud permission in memory for up to ten minutes. Each update still needs confirmation. In dev.11, clear **Scan next cover** and use **Choose image** on Home to pick another photo.
5. Choose **Save a copy and open** or **Save revised copy** to leave the source untouched. If the update option is missing, the provider may allow only reading or temporary access. Keep the copy and use **Export copy** to pick a new destination.

**Before replacing an original**, keep a backup and close other editors. BCM checks the original before writing and reads it back afterward. Android Files needs persistent read and write permission for that exact document. A provider write is not atomic and an interruption may leave the original incomplete. Check the provider app for remote sync. If the result is uncertain, inspect the original before retrying to avoid duplicating a row. Concurrent cloud edits can also conflict. Personal OneDrive updates support files up to 250 MB.

### Edit an existing record

Choose the path that suits the task.

* **From a row**, open **Workbook comments & images → Catalogue**. Search for a title, then tap **Edit record** on its card or **Edit** in its table row. BCM opens that worksheet and row even when the view includes multiple sheets.
* **From the form**, tap **Add record → Edit existing**. Choose the worksheet and the existing row. Check the title and row number before changing a field.

Tap **Review changes** to compare the original and revised fields. **Keep editing** returns to the form. **Save revised copy** saves a separate Excel workbook, verifies the edited row and opens the copy. **Export copy** saves the revised workbook to a location you choose. BCM keeps the original workbook, existing notes and cover pictures. Use Excel to change formulas, numeric cells, merged cells and hyperlink targets. Protected and signed files must be edited outside BCM.

## Search

### Offline comparison

Choose a workbook and a cover on **Home**. Enter the **Cell range** containing the pictures, then tap **Find matches in this workbook**. **Search → Workbook** shows up to five matches with the cell, source, cosine similarity and percentage. This works in airplane mode.

**Save this scan as a session** opens the folder picker. Choose or create a folder to save the comparison as one session. Workbook match rows stay separate from **Bookmarks**.

### Read printed text

Open **Search → Online → Text**. New installs start with PaddleOCR. BCM keeps your saved engine choice when you upgrade. Choose **PaddleOCR** and tap **Read on device** for offline recognition. To use **Chrome Lens**, enable **Use online services** and tap **Send to Google for text**. Set optional language and translation hints under **More → Chrome Lens languages**. Copy only the lines you need. You can choose a line for the editable catalogue query. Reading a cover never submits a search.

### Reverse-image discovery

1. Choose or scan a cover on Home. You can also start from **Search → Online → Image** with **Use online services** enabled.
2. Tap **Search with Google Lens** to send a re-encoded JPEG of the cover to Google. If prompted on Home, choose **Turn on and search**. Google’s web image search opens inside BCM Plus.
3. Tap the matching result link to import it. If you have a workbook ready and the link identifies an exact product in an enabled catalogue you selected, BCM can request its details and open the record form. You can tap **Cancel lookup** while it checks. Review suggested values before saving. Nothing is saved to your workbook automatically.
4. A selected picture with a single source and a usable caption can open the form with a suggested title and link. For a BOOTH, minne, Creema or BASE listing, BCM can suggest the title inside Japanese quotation marks and leave out the seller and shop. An exact catalogue title takes priority. For a new record, BCM uses the sheet’s editable URL field if present. Otherwise, check the source website in the form and review. BCM makes the title a clickable Excel link without adding a column. A cover note can share the same cell. If neither field is editable, BCM warns that the link cannot be saved. Other links stay in the review list. With a workbook open, choose **Use in record** on a result to bring it into the form. Where offered, **Use without lookup** skips the catalogue request.

**Choose a result from All or Images.** Choose **Images** in the toolbar to switch to Google’s image grid for this cover. Google may call it **Visual matches**. Choose **All** to go back. If a shortcut is missing, use Google’s own tabs. Scroll the picture into view, tap **Pick result**, then tap the picture. Check the preview and choose **Use image as cover** to crop the visible part. Cancelling crop review keeps your previous cover. To import a source, choose the address under the preview. If Google uses a redirect, wait for BCM to check the selected link. **Page links** also lists sources from the current page. When a card hides its source, open its preview in Google and try again.

For a BASE shop on `thebase.in`, select the item link. If a caption is missing, BCM Plus checks the public page for that seller and item. Review the suggested title before saving.

A single picture can have several links to the same product. When BCM Plus can confirm that they identify one listing, **Pick result** offers one address. If the links lead to different products, you can still use the picture. Open **Page links** to choose the source yourself.

**Check the suggestion.** If two labels on one picture disagree, BCM Plus can still offer the matching product link. It leaves the conflicting caption out and checks supported listings for a title. If the title stays blank, enter it in the form.

**Change blurred results.** Choose **SafeSearch** in the Lens toolbar. Tap **Turn off blur** when available and wait for **Google SafeSearch is off.** Then choose **Refresh results**. Google stores this choice in the in-app browser. Reopen **SafeSearch** to check it. If **Refresh results** is unavailable, the change may apply on your next search. A managed account or network can lock this setting. BCM uses the picture as displayed.

**If a shop button is missing.** Scroll the Lens results and pause on the matching cover. BCM checks the page again without sending the image a second time. Check the shop and item number before tapping. If the result still has no button, open the product page, copy its HTTPS link and return to **Image → Add a source link from results → Paste page link → Add to review → Use in record**. A thumbnail link cannot identify the product.

**If you use an external app**

Choose **Use Google app** inside the search window or **Choose another image search app** on the Image screen. Results stay in that app until you bring a link back.

- Open the matching page and choose **Share → BCM Plus**. Check the address in **Review shared source**, add a title if useful and tap **Add to review**. Choose **Cancel** to discard it. If online services are off, **Turn on and add** asks you to enable them.
- Alternatively, copy one HTTPS page link. Return to **Image**, expand **Add a source link from results** if needed and tap **Paste page link**. Check the address and tap **Add to review**. Reviewing a shared or pasted link leaves the page closed.

If Android closes BCM during a search, BCM can recover your cover and reconnect to the unchanged local workbook for up to 20 minutes. Restarting your device ends recovery sooner. The encrypted recovery file stays in private app storage and contains no source links or tokens. BCM removes it on use and cleans up expired files while running or at relaunch.

For a second opinion, use **Set up SauceNAO** with your own key, then **Send cover to SauceNAO**. BCM stores the key using Android Keystore. You can replace or remove it. For **IQDB in browser**, search on the site yourself and paste one result per line, such as `92% https://example.org/works/123`. Each service has its own similarity score. The app keeps those scores separate.

Use **Confirm** or **Reject** to record your judgement. A missing preview does not prevent you from opening or saving the link. Dismissing a candidate removes it from this view and keeps saved items. Use **Bookmark** or **+ Wishlist** to save an individual result.

### Online search

Open **Search → Online → Catalogue** and enable **Use online services**. You can search without a photo or OCR.

1. Enter a title, ISBN, work ID or supported link. Try `author:A. Kim` for a library lookup, `circle:Blue Archive` for a DLsite circle, or a DLsite RJ, BJ or VJ code for one work. Check the query before sending it.
2. Under **In-app catalogues**, select the sources to use. **General-book sources** controls Open Library and Google Books together. DLsite has its own switch. Deselecting a source keeps its row available. Disable its plugin to hide the row.
3. Use **Change** to set a maximum of 5, 10, 20, 30 or 50 results. Tap **Search selected platforms**. BCM sends the query to compatible selected sources. An ISBN goes to the general-book sources. A recognized DLsite link uses only its work ID at DLsite.
4. Check each provider's status. A skipped or blocked provider could still have the book. Use **Open ↗** to continue in your browser or change the query and submit it again. Results from other providers remain usable.

New installations select Open Library, Google Books and DLsite. Select each extra site you want to receive your searches. Enabling a plugin by itself leaves those extra sites unselected.

* **Doujin Shop Search** can look up titles and circles on Melonbooks and Toranoana. For a product page, paste its link or try `mb:123456` or `tr:040031349232`. Suruga-ya accepts a product link or an ID such as `sy:501000001`. Use your browser for its keyword search.
* **Explicit Database Search** can look up manga via MyAnimeList metadata from Jikan, books from Doujinshi.info and public gallery metadata from E-Hentai. Some sites contain explicit adult material. For a manga ID, try `mal:123`.
* Use a browser link if a site blocks the lookup or leaves fields blank. nhentai and Doujin no Mori are browser-only. Sign-in and age checks happen on the site. Opening a link does not select that site for later searches.

**Bookmark all platform results** and **Bookmark all discovery results** save their own lists. **Add entire result profile to wishlist** saves the comparison and eligible search results together to a folder. **Search → Bookmarks** shows saved results from this search. Open **Wishlist → Bookmarks** for the whole collection.

## Wishlist

### Folders
**Create folder**, name it, and open it. A folder shows its **sessions** (each matching/search
operation) and any items saved directly into it. Open a session to see its results, with bookmarked
results first.

* Folder delete removes its sessions; bookmarks and items shared with other folders stay.
* Session delete removes that session's results; bookmarks and other sessions stay.
* Every folder row has a **pencil** (rename) next to the bin, and so does every **result profile** row:
  the same dialog, the same rules (the name is trimmed; an empty name keeps the current one; two
  profiles may share a name), and the profile keeps its id, folder, results and bookmarks.

### Bookmarking a result that is inside a profile
Open a profile and each result row offers **★ Bookmark**. It saves that work in `Bookmarks` **and
leaves it in the profile**, because a profile entry and a bookmark are two independent references to
the same work: nothing is copied, nothing is duplicated, and removing one never removes the other.
Tapping **★ Bookmarked** again removes only the bookmark.

### Bookmarks
**Create bookmark** accepts a required title and an `https://` URL (other fields are optional and
stored exactly as typed); an optional image can be chosen, replaced or removed in the same form.
Bookmarks:

* survive restarts and do not depend on the current image, OCR output or session cache;
* are filtered by title/domain and sorted by Added, Title or Domain from the drawer under the list
  header. The strip itself is transparent; pull the blue grip (or tap the strip) to hide or show the
  panel. It animates open and closed, remembers whether it was open, and the filter text, the sort
  choice and any expanded card survive a tab switch;
* are drawn with the same card as the Search results: cover, title, artist line, price or identifier,
  source and match-type chips, and a chevron that expands the description, price, availability,
  identifier, artist, circle, source and the original URL. The pencil (**Edit bookmark**) and the red
  bin sit at the end of the tag row;
* can be opened in the browser with **Open website**;
* can join a folder with **+ Add to wishlist** at any time, including after a restart.

### Batch actions: select several items and act once

This is the "shopping app" workflow: select many rows, then apply one action.

| Where | How to start selection |
|---|---|
| **Wishlist > Folders** | the **Select folders** button under *Create folder*, or long-press a folder card |
| **Wishlist > Bookmarks** | the **Select bookmarks** button under the filter (open the drawer if it is closed), or long-press a bookmark |
| **Inside a folder** | **Select sessions** / **Select items** above the list, or long-press that row |
| **Inside a session** | **Select results** above the results, or long-press a result |

While selection mode is on:

* the panel at the top shows **n selected**, a one-line explanation, and **Select all / Clear / Done**;
* every eligible row shows a round check mark, and tapping a row toggles it (it never opens it);
* **Select all** selects only the rows currently shown, never a hidden one;
* **Done** (top panel or bottom bar) or the system Back button leaves selection mode;
* the bottom bar repeats the count and holds the actions, so they stay reachable on a phone.

| List | Copy | Move | Delete |
|---|---|---|---|
| Bookmarks | into any wishlist folder; the bookmark stays | not offered (a bookmark *is* a Bookmarks membership) | removes the bookmark only |
| Folders | a copy of the folder with copies of its sessions and direct items | not offered (folders are flat here) | the folder with its sessions and items |
| Sessions (profiles) | a new session with the same results | to another folder | the session and its results |
| Saved items in a folder | into any folder | to another folder | removes it from that folder only |
| Results in a session | into a folder | into a folder, leaving the session | removes it from the session, never a comparison row |

What each action really does:

* **Copy** adds a membership in the destination. The source is unchanged, the same item is never
  duplicated, and an existing membership is skipped and counted in the report.
* **Move** removes only the membership in scope (this folder, or this session) and adds the target
  one. A bookmark, and any other folder or session membership, survives.
* **Delete** asks first, naming the count and the scope, e.g. "Remove 3 bookmark(s)? Only the bookmark
  is removed. Wishlist folders and sessions keep their copy." Cancel changes nothing.
* **Nothing is guessed.** After every batch the list is re-read from storage; a partial result is
  reported ("2 skipped (already there)", "1 failed") and the screen shows exactly what was persisted.
* **No undo.** The store has no safe reverse write, so the confirmation dialog is the safety step.
* Workbook comparison rows are never promoted, moved or deleted one by one.
* A selection holds **one** kind of row at a time (bookmarks, or folders, or sessions, or items, or
  results), so a mixed selection cannot silently skip an incompatible item. Switching lists always
  starts a fresh selection.
* A result selected inside a session moves **into a folder**, not into another session: a session is
  the record of one search and its results are not rewritten by a later action.

Manual check on a device (no emulator was available for this build):

1. Bookmark three results, open **Wishlist > Bookmarks**, tap **Select bookmarks**.
2. Tap all three rows: the panel says *3 selected* and each row shows a check mark.
3. Tap **Copy**, choose a folder, confirm: the folder shows the three items and the bookmarks remain.
4. Select the same three again, tap **Remove**: the dialog names *3 bookmark(s)*; **Cancel** keeps them.
5. Repeat and confirm: the bookmarks disappear, the folder still shows its copies.
6. In **Folders**, select two folders, **Copy**: two new "(copy)" folders appear with the same contents.
7. Inside a folder, select two sessions, **Move** to another folder: they disappear here and appear there.
8. Inside a session, select a result and **Move** it to a folder: the session keeps its other results.
9. Press **Done**: tapping a row opens it again instead of selecting it.
10. Restart the app: the persisted lists match what the screen showed before the restart.

## More

The **Author** page includes bundled badges for Bash, Java, Kotlin and Git. These stay visible offline even before a successful profile refresh. The public profile can refresh when you reconnect.

* **Use online services** starts off on a fresh install. Turning it on still leaves each search or cover submission up to you.
* In **Chrome Lens languages**, **Language printed on the cover** is the source language. For a Japanese cover, enter `ja`, or leave it blank so Lens detects it. **Translate into** is the requested output language. Enter `en` for English, or leave it blank to keep the text in its original language. The settings apply to Chrome Lens. On-device PaddleOCR reads the cover without these hints or translation.
* The Author profile README starts expanded. Tap **Collapse** for a shorter preview and **Expand** to restore it.
* **What runs where** lists which features run on your device and which providers are available in your edition.
* Storage counts and **Clear online session cache**.

## Workbook comments & images

On **Home**, choose a local or saved workbook. Tap the **Workbook comments & images** row in **Workbook** to browse notes, worksheets and embedded pictures or export original image files. Reading the saved copy is local. Opening a linked cloud workbook can also check its source availability.

* **Comments** lists each commented cell. The marker says what it holds: **T** text only, **▣** one or
  more images, **!** an image reference that could not be resolved. The sheet chips narrow the list; tap
  a row for the author, the full note text and the pictures.
* **Images** shows every picture stored in the workbook, including the ones no comment uses (marked
  *No association found by this previewer*).
* Tap a thumbnail for a full-screen view. **Export** saves the image's original bytes to a location you
  choose; the workbook itself is never touched.
* Reopening the same workbook reuses the cached result (it says *cached* next to the name); **Rescan**
  reads it again.
* Threaded comments are the newer kind and are not notes: the screen reports when they exist, but only
  legacy note pictures are shown.

### Finding the worksheet cell of an image (v2.4.0-dev.1)

Every picture and every catalogue record can be traced back to where it lives in the workbook, but only
when the workbook itself proves the link.

* **From an image.** In **All images**, a linked row shows **Go to source** (the list) or **Source ↗** (the
  grid); the full-screen view has the same action. The app opens the worksheet at the cell the picture's
  note is attached to.
* **From a comment.** Open a comment and press **Go to this cell**.
* **From the catalogue.** A record has **Go to row**; the worksheet opens at that row, with the row marked
  as a row — the cell shown next to it is the row's first field, not a claim that the record is a cell.

What the view shows: the worksheet's own column letters, the verified row highlighted, the verified cell
marked, the catalogue header when the sheet is a table, and six rows of context either side. **Back to the
list** (or the system Back) closes it and leaves the section, the worksheet filter, your search text, the
filters, the sort order and any selection exactly as they were.

**Check a linked title.** Tap the underlined title to review the destination. If the workbook stores the web address and the page section separately, **Open Link** keeps both parts, including the text after `#`.

**A cell in this view behaves like a cell in the table.** It is drawn the way the workbook shows it — a date
column reads `2024-01-01`, a percentage `12.35%`, an ordinary number keeps its digits — and a cell the
workbook links is blue and underlined. Tap any cell (the header cells included) to open the same dialog the
Catalogue table uses: the whole value, **Copy**, **Open Link** when the workbook really stores a destination,
and **Back**. Copy takes what you see, and Open Link goes to that cell's own link; the dialog names the
worksheet and the exact cell (`LIST!F12`) plus the column's header, and it always describes the cell you
tapped, whatever you have scrolled to.

When there is nothing honest to show, the app says so instead of inventing a place:

* **No association found by this previewer** — the picture exists but no note points at it, so there is no
  source location and no button.
* **Unresolved reference** — a note points at a picture that is not in the workbook. The comment still
  shows the note's cell, but the picture itself has no location.
* **A note with several locations** lists all of them and lets you choose.
* **The workbook is no longer available** — if the file was moved or deleted after the preview opened, the
  view says so instead of drawing an empty grid.

### Checking a workbook: Insights (v2.4.0-dev.2)

The preview has a fourth tab, **Insights**, with five screens, in this order: **Health, Analytics, Gallery,
Timeline, Fields**. All of them read the same records, so a problem you see in *Health* is the same record you
see in *Gallery* and on the *Timeline*. Nothing here changes your workbook, and everything works offline.

The **Insights** entry in the tab row shows two lines: the name, and the number of confirmed problems
underneath (`3 errors`, `0 errors`, `reading…` while the report is being built, `—` before it exists). The
count never disappears, so you can always tell whether a workbook has been checked.

* **Health** checks the workbook and lists what is wrong: worksheets that could not be read, records with no
  title, missing optional values, a URL or a date that cannot be read, the same product ID twice, rows that
  look duplicated, a note that points at a picture the workbook does not contain, pictures nothing points
  at, and records with no verified cover. Each card says which worksheet row or picture it is about, why,
  and what to do. **Errors** and **Warnings** are confirmed problems; **Info** is missing optional data or a
  coverage note. The chips filter by severity and by area, and **Go to source** opens the row through the
  source view from an earlier release. The report never repairs anything.
* **Analytics** counts records, worksheets, covers, missing values, duplicate IDs and possible duplicates,
  and groups them by Circle, Artist, tag, worksheet and publication year. The rules are printed on the
  screen: one record is one row of the sheet, a blank cell counts as *missing* and never as zero, and
  possible duplicates are shown but not subtracted from the totals.
* **Gallery** shows one card per record with its cover, title, Circle, Artist, product ID and source row.
  Filter for *With cover*, *No cover*, *Missing title* or *Missing metadata*, search the text, and sort by
  title, Circle, Artist or source order. A record with no cover shows *No cover* — nothing is filled
  in to make the card look complete. **Open** shows the cover full screen; **Source** opens the row. The
  search bar sits in its own band above the filter chips, separated by a hairline.
* **Timeline** groups records by year, newest or oldest first, and keeps records whose date is absent or
  unreadable in **No date known** — they never disappear. **Published** and **Acquired** read the two columns
  you assigned (see below) and never borrow each other's. **Go to row** opens the source view for that record.
  It can be searched and limited to a year range, and it starts at the top when you switch between Published
  and Acquired.
* **Fields** maps the worksheet's own columns to the app's fields: Title, Circle, Artist, Product ID, URL,
  Price, Description, Publication date and Tags. Tap a field, pick the column, and the preview under the
  list shows what the records will look like. Orange issues mean a column is missing, appears twice, or is
  used by two fields. **Apply mapping** uses it for the reports; **Save profile…** stores it by name so the
  same layout can be reused later. A profile remembers column *names*, so inserting a column in Excel does not
  break it, and Circle and Artist stay two different fields. It also remembers **one mapping per worksheet**,
  because two worksheets rarely have the same header row: saving while one worksheet is open keeps every other
  worksheet's own mapping instead of copying the one on screen over them.

### Filtering Health, Analytics and the Timeline (v2.4.0-dev.4)

**Which worksheets a report covers.** *Health* and *Analytics* each begin with a **Worksheets:** bar — *All
worksheets*, a single name such as *LIST*, or *2 of 3 worksheets*. Tap it to open the picker: every worksheet
of the open workbook is listed with its record count (and marked hidden or "no catalogue table" where that
applies). Tick any combination and press **Use these worksheets**; **All worksheets** clears the selection.
The numbers are then recalculated for that selection — tiles, error/warning/info counts, category chips,
duplicate groups, the distributions, the year breakdown and the cover totals — not just filtered on screen.
Health and Analytics keep separate selections, and a worksheet that no longer exists is dropped from the
selection (if nothing is left, the report goes back to *All worksheets*).

**Searching the timeline.** In *Insights → Timeline*, the search field matches a record's title, Circle,
Artist, product ID and worksheet row. **Years: …** opens a list of the years that timeline actually has, and
you can set a *from* year and a *to* year independently (*Any year* clears one). While a filter is active the
row shows *x of y record(s)* and a **Clear filters** action; if nothing matches you get "No record matches
this filter" and the same reset. Each date meaning keeps its own filter, so a search you typed for
*Published* does not narrow *Acquired*. Records whose own date is unknown are never given a year to fit a
range: they are left out and the screen says how many.


### Every column, and the two date columns (v2.4.0-dev.3)

**Seeing all columns.** The *Catalogue* tab now has a **Cards / Table** switch. *Cards* is the record list you
already know. *Table* draws the worksheet itself: every column the sheet uses, in the workbook's own order,
with Excel's column letter above each header, the row number held still on the left, and one sideways scroll
that moves the header row and the values together — so `ツイッター`, `ツイッター (ユーザー名)`, `ミスキー` and
`ミスキー (ユーザー名)` at the right edge of a wide sheet are reachable instead of cut off. Tap a row number to
open that row in the source view. A column whose header cell is blank still appears, labelled with its letter
(*Column C*), because the values below it belong to it.

**Choosing the date columns.** In *Insights → Timeline*, press **Choose date columns…**:

1. Pick the worksheet (only shown when the workbook has more than one catalogue sheet).
2. Choose the row **Published timeline** or **Acquired timeline** — they are independent.
3. Tap the column that holds that date. The dialog shows how many of its values can be read and a few real
   examples (`43465 → 2018-12-31`), and it never chooses a column for you, even when a header says
   `出版日付`.
4. **Save** keeps it for this workbook and this worksheet; **Clear both** removes both; **Cancel** changes
   nothing.

The assignment is remembered for that workbook only, and it survives closing the app. If the column is later
renamed or deleted, the timeline says the column is gone and asks you to choose again instead of reading a
neighbouring column. Excel date serial numbers (a cell that shows a date but stores `43465`) are read as dates
in the columns you picked.

### Choosing the worksheets a gallery shows, and reading dates (v2.4.0)

**Limiting the gallery to some worksheets.** In *Insights → Gallery*, the filter area starts with
**Worksheets: …**:

1. Tap it. The picker lists the workbook's own worksheets, each with its record count and whether it is
   hidden.
2. Choose **All worksheets**, one worksheet, or any combination. **Use these worksheets** applies the choice;
   **All worksheets** clears it; **Cancel** changes nothing.
3. The bar then reads *Worksheets: LIST* or *Worksheets: 2 of 3 worksheets*, and the count line says how many
   records the grid is showing out of the ones those worksheets hold.

The choice is a filter on the records themselves: *Search*, *With cover*, *No cover*, *Missing title*,
*Missing metadata*, every sort order and the scroll reset all work within it, so *LIST* + *No cover* shows
exactly that worksheet's coverless records. Gallery, Health and Analytics each keep their own choice. A
worksheet you renamed in Excel stays selected; one you deleted is dropped from the selection rather than
leaving an empty grid.

**A blank row inside a catalogue is reported, not hidden.** A sheet ends a table with an empty row, so the
app stops reading there — that is deliberate, because rows below could be an unrelated block. When data
does continue below the blank row, *Catalogue* now says so under the record count ("LIST: 5 rows below
empty row 5 not read"), the Table view repeats it under that worksheet's header, and *Insights → Health*
lists it as a warning with the row numbers. Nothing about the stop rule changed: the record count is
still the rows above the gap.

**The image range a fresh install starts on.** The matcher reads pictures from a cell range; it used to
start at `A1:B20`, which is narrower than the doujin layout (24 columns in `A:X`, covers in the title
column `D`), so a first run could find nothing. It now starts at `A1:Z5000`, and a range you type
yourself is kept. If a scan still finds no images, the message names the range it used and reminds you
that covers usually sit in the title column.

**Dates and percentages in the Catalogue table.** In *Home → Workbook comments & images → Catalogue → Table*, a cell
that Excel formats as a date is shown as a date (`2018-12-31`, or `2018-12-31 14:30` when it also carries a
time) instead of the serial number behind it (`43465`), and a cell formatted as a percentage is shown rounded
to two decimals (`12.35%`) instead of its stored fraction (`0.123456`). A price, a page count, a rating or a
product number is left alone: the app reads each cell's own format, so a bare number is never turned into a
date. Changing the date display leaves workbook values untouched.

**Timeline has two meanings.** *Published* and *Acquired*, each reading the column you chose, with their own
search and year range. There is no *Imported* mode any more.

**The order inside one date.** *Insights → Fields → Default order* lets you pick the column that says what
order your collection is in (a serial number, a shelf position — any header, in any language). The card has
its own buttons: **Change** (or **Choose column** when nothing is mapped yet) opens the same column picker the
other fields use, **Clear** unmaps it, and **Use detected** puts back the column the app found by itself — a
line under the buttons says which column that is. The preview shows what the chosen column holds: how many
values are numbers, how many are text, how many are blank, and a few examples. It is optional, and each
worksheet remembers its own mapping, so it is still in effect next time. When several records share a Published
or Acquired date, the timeline lists them by this column ascending (`2` before `10`); a record with no value
comes last and keeps its worksheet row as the final tie-break. Nothing is filled in for it.

**A mapping belongs to one worksheet.** *Fields* shows the worksheet you pick at the top, and everything you do
there — **Apply mapping**, **Save profile** — changes that worksheet only. The other worksheets keep their own
mappings, so a profile saved while one worksheet is open cannot blank out another worksheet's fields: saving
carries every other worksheet's mapping forward (from the profile you were viewing, or from its own detected
headers), and a blank you clear stays cleared on that worksheet alone.

**Detected and your profiles are views you switch between.** The chips under the picker choose which
configuration is shown *and used*: **Detected** is what the app finds in the workbook by itself, and a saved
profile is what you stored. Picking one does not copy anything into the other — switch to your profile, back to
**Detected**, and back again, and each one is exactly as it was. **Detected** is blue whenever the mapping in
effect is the one the app would have found by itself: applying an unchanged mapping keeps it blue (and stores
nothing), while changing an assignment, clearing one, or viewing a profile that differs turns it grey. Putting
the detected column back — or pressing **Detected** — makes it blue again. Switching also drops edits you applied
but did not save, so use **Save profile** for anything you want to keep.

**Your selections are remembered.** The worksheet filter of Health, Analytics and the Gallery — each one
separately — and the year range of each timeline come back when you reopen the workbook or restart the app.
They are stored per workbook in the app's own folder (`files/mappings/insights-views.json`); a selection that
names a worksheet the workbook no longer has is dropped rather than applied to a different one.

**Numbers show at most two decimals.** A similarity score reads `0.81`, and a workbook cell whose Excel
format declares decimals reads `1234.57` instead of `1234.5678`. Whole numbers, identifiers, serial numbers,
row numbers and dates are never reformatted, and nothing is rounded before it is saved, sorted, filtered or
exported.

**Rescanning while you are in Insights.** The **Rescan** button in the preview header re-reads the workbook
from the file. Every Insights function is rebuilt immediately — Health, Analytics, Gallery, Timeline and
Fields — so you do not have to leave the directory and come back. Your profiles, worksheet selections,
filters and chosen date columns are kept, the panels say they are reading while it runs, and if the file
cannot be read the reason appears in place of the reports. The button is the same blue as **Import** on
*More → Saved workbooks*.

**Working with a table cell.** In *Catalogue → Table*, tap any cell to open a dialog in the middle of the
screen showing that cell's value:

* **Copy** puts the value you see on the clipboard (the displayed text — not the link's address, and an empty
  cell says it is empty).
* **Open Link** appears only when the workbook itself stores a link for that cell. A web address opens in your
  browser; a link that points at another place in the workbook opens that cell in the app's own source view.
* **Back** closes the dialog, and so does a tap outside it.

Cells the workbook links are drawn in the accent colour and underlined, so you can see them before tapping. A
cell whose text merely looks like a web address is *not* a link: only what the file stores counts. Links the
app cannot follow (a local `file://` path, a defined name, an address no installed app handles) are shown with
their destination but offer no **Open Link**. The **source location** view uses this same dialog for the
worksheet cells it draws, so a value, a link and a copy behave identically in both places.

**The worksheet picker** is opened from the section you are in — *Comments*, *Images* or *Catalogue* — rather
than from a single button in the header: Health, Analytics and the Gallery keep their own independent
worksheet scopes, and a shared button suggested otherwise.

### Saved workbooks (More → Saved workbooks)

Importing a workbook here keeps a private copy inside the app, so it still opens if the original file
moves or is deleted. The list shows the name you gave it, the original filename, its size, when it was
last opened and (after the first open) how many sheets, comments and images it has.

* **Rename** changes your label only; the file is never renamed.
* **Pin** keeps a workbook at the top; the rest are ordered by last opened.
* **Remove** deletes the app's copy and that workbook's parsed cache. The original file you imported is
  not touched.
* **Storage** reports the copies and the regenerable caches separately. **Clear parsed caches** frees the
  caches and keeps every saved workbook.
* **Compare** on two rows (then **Compare** in the selection bar) opens a read-only comparison of the two
  saved workbooks. It matches worksheets by **name**, so a renamed sheet is shown as one removal plus one
  addition rather than silently paired. You get workbook order, per-sheet visibility, each sheet's
  declared used range, comment counts, verified image links, unresolved references, media and unreferenced
  media, plus catalogue record/header differences. Values the parser could not establish are shown as
  *unknown* and never as `0`; if one side cannot be read, that side is marked as failed instead of showing
  a comparison of zeros. Identical totals are not presented as proof that the workbooks are the same, and
  this is not a cell-by-cell diff — comparison leaves both workbooks unchanged. BCM never runs macros.

### Worksheet picker, images and catalogue

* On **Home** and the **Search → Workbook** tab, *Saved* uses a workbook you already imported
  (More → Saved workbooks) as the scan source. *Choose file* imports a workbook and requests a link to the original.
* **Name** sorting in the Images view is natural: `image2.jpg` comes before `image10.jpg`, and the
  association chips (*All* / *Linked* / *Unreferenced* / *Unresolved*) are mutually exclusive.
* **Sheets** (in the preview header) lists every worksheet with a search box, hidden sheets labelled, so
  you never have to swipe an overflowing tab strip.
* **Images** has a search box (file name, sheet, cell, title, author, circle…), filter chips with counts
  (linked / unreferenced / unresolved), sorting, grid (with S/M/L thumbnail size) or list, and multi-select → **Export…** into a
  folder you pick. A `manifest.csv` is written next to the copies. Unresolved references are listed
  separately and never called unreferenced. A linked image also offers **Go to source** (see *Finding the
  worksheet cell of an image*).
* **Catalogue** finds the workbook's own table from its header row and searches all of its columns; each
  record says whether a verified image is linked to it, and **Go to row** opens its worksheet row.

## Google Drive file selection

* **From Home**, tap **Choose file** to open Android Files and save a linked copy where the provider permits access. Check the workbook card for **Original file linked** or **Copy only**.
* **For both Drive options**, tap **Home → Workbook → Google Drive** or **More → Saved workbooks → Google Drive**. **Import** in Saved workbooks also opens the Android file picker and keeps a copy.

Choose **Google Picker** for a Google account and a single Excel workbook. BCM asks for the `drive.file` permission, which allows modification of selected files. BCM can read that workbook and update it after your confirmation. Use **Rescan** or **Source details → Check source with Google Picker** to check the same file again. Google may ask you to choose the account. A changed workbook opens as a separate saved copy. An unchanged copy can open without downloading it again.

Google Picker may show all file types. Search by file name, select one .xlsx or .xlsm workbook and tap **Insert**. If Google closes or reports code 8, tap **Retry Google Picker**. A retry of an existing link still checks that exact file. You can also choose **Open Android Files** and select Drive in the side menu.

Choose **Open Android Files** to use the system file picker without signing in to Google through BCM. Open the side menu, choose **Drive** and select an .xlsx or .xlsm workbook. If Drive is missing, sign in to the Drive app first. A file selected from Downloads links to that download. Android can retain permission to read that document and, if the provider allows it, to update it after review. **Source details → Check source** and **Rescan** compare the original bytes, even if the file size is unchanged. Use **Import and open new version** to open a changed workbook separately. If permission expires, re-link the original.

Both methods keep a local copy for offline use. BCM does not run a background sync. The Android provider may sync independently. A confirmed update can also reach Drive through a writable Android Files link. The document provider controls when it syncs. Identical content from a different cloud file keeps a separate source link. The account-wide Drive browser has been retired. You can still reopen older saved copies.

**Reconnecting an older Drive import.** Your saved workbook stays on the device. Open **Source details**, choose the re-link action and select the original file through **Drive** in the Android picker. BCM checks that its contents are byte-for-byte identical to the saved copy before changing the link. A matching filename alone is insufficient. If the file has changed, import it separately to keep both versions.

## OneDrive (v2.6.0)

The personal OneDrive browser uses read access. If sign-in is unavailable, choose **Open Android Files** and select OneDrive from the side menu if it appears. Opening a saved copy can check its source. You can confirm an upload in the record form. An imported workbook is a normal saved workbook that lives on
the device, and it opens with no connection at all.

Only **personal Microsoft accounts** can sign in. Work or school accounts are not supported, and the app
asks for `Files.Read` and `User.Read` to browse. Updating a record requests a separate `Files.ReadWrite` and `User.Read` grant. This permission can cover your other files. BCM checks the importing account and sends the update only to the selected file.

### 1. Import a workbook you already have on the device

*More → Saved workbooks* → **Import** → pick an `.xlsx` or `.xlsm` file. Nothing about this changed in
v2.6.0, and it needs no connection.

### 2. Sign in to OneDrive

*More → Saved workbooks* → **From OneDrive**. With no account the panel shows **Sign in**, which opens
Microsoft's page in your browser. Closing that page without signing in is **not** an error: the panel just
keeps its button. The header shows *Signed in as &lt;your account&gt;* once you are in, and **Sign out**
clears the account at any time (it never deletes your saved workbooks).

If the build you have was compiled without the Azure configuration, the panel says *OneDrive sign-in is
not configured in this build.* — that is a build problem, not a sign-in problem.

### 3. Browse your folders

The panel opens at the top of your drive. Folders are listed first, then `.xlsx`/`.xlsm` workbooks; other
file types are not shown and cannot be imported.

* Tap a folder row (or its *Open*) to go into it. The breadcrumb at the top (`OneDrive / Catalogue / Covers`)
  shows where you are.
* **↑ Up** goes back one folder.
* When a folder has more entries than fit on one page, a **Load more** row appears at the bottom; it loads
  the next page and appends it.
* An empty folder says so instead of showing nothing.
* If a folder cannot be read, the panel shows the reason and a **Retry** action — except for a sign-in
  problem, where the panel returns to **Sign in** instead (retrying cannot fix an expired sign-in).

### 4. Import the workbook

Tap a workbook's row (or its *Import*). A progress bar appears: it shows a percentage when OneDrive
reported the file size, and an indeterminate bar with *size unknown* when it did not — the app never invents
a percentage. **Cancel** stops the download and deletes the partial file; nothing is saved.

When the download finishes and the bytes have been validated as a real workbook, the panel says the
workbook was saved and offers:

* **Use it now** — opens it as the current workbook (the same flow as *Saved* on Home/Search).
* **Done** — closes the panel; the workbook is in *Saved workbooks* either way.

A file that is not a genuine OOXML workbook is rejected, and the rejected bytes are deleted. If the same
workbook is already saved with the same link and bytes, the app reuses that entry. Different cloud items keep separate links.

### 5. Open a saved workbook offline

*More → Saved workbooks* → tap a row (or **Saved** on Home/Search). The workbook is read from the app's own
copy. Airplane mode, a signed-out account and a deleted remote file all make no difference to opening it.

### 6. Rescan a workbook that came from a file

For an unlinked local copy, **Rescan** reads the saved workbook from disk. For a [linked picker import](#google-drive-file-selection), it also checks the original for changes.

### 7. Rescan a workbook that came from OneDrive

The same **Rescan** button, but for a OneDrive-origin workbook it also asks OneDrive once whether a newer
version exists. The local copy is what you see either way; the check only decides what the app offers. One
of these appears:

| What the check found | What you see |
|---|---|
| the same version | *Up to date with OneDrive.* |
| a newer version | the question in step 9 |
| metadata it cannot compare | *Could not tell whether the OneDrive copy changed. The saved copy is unchanged.* |
| the file is gone from OneDrive | *This workbook is no longer in OneDrive. The saved copy still opens; rescan it locally, or import the file again.* |
| no connection | *Offline: showing the copy saved on this device. The workbook was not checked for changes on OneDrive.* |
| slow or unstable connection | *OneDrive took too long to answer. The saved copy was rescanned instead.* |
| the sign-in expired | *Your OneDrive sign-in expired. Sign in again to check for changes.* |
| throttled by Microsoft | *OneDrive is busy. Try again in about n second(s).* (or *… shortly.*) |
| other server problem | *OneDrive failed (HTTP n). Try again later.* |

### 8. Read the outcome correctly

* "Up to date" is only said when the app could actually compare the versions.
* A **missing** file and a **network failure** are never confused: only a genuine "not found" produces the
  deletion wording, and even then nothing is deleted — the saved copy stays and keeps working.
* A cancelled or failed update is never reported as a successful one.

### 9. Confirm or cancel an update

The app asks, exactly:

> A newer version is on OneDrive (&lt;size&gt;, &lt;date&gt;). Update the saved copy? The current copy stays
> until the new one is verified.

* **Update** downloads the new version, validates it, and only then replaces the copy on the device. During
  the download a progress dialog appears; **Cancel** stops it and reports *Update cancelled. The saved copy
  was not changed.*
* **Keep current** changes nothing — not the copy, not its recorded version — and only notes that the check
  happened, so the next Rescan offers the update again.

If the update fails for any reason (no connection, a broken download, a full device, a file that is not a
workbook), the **old copy is kept byte-for-byte**, its version information is not updated, and the app tells
you why. The workbook is then reopened from the copy on the device.

### 10. Understand the error messages

| Situation | Message |
|---|---|
| import or browse with no connection | *No internet connection. OneDrive workbooks can only be imported online. Workbooks you already saved still open and rescan offline.* |
| connection lost mid-download | *The connection was lost while downloading &lt;name&gt;. Nothing was saved. Retry when you are back online.* |
| download timed out | *OneDrive took too long to answer while downloading &lt;name&gt;. Nothing was saved. Retry when you are back online.* |
| expired sign-in | *Your OneDrive sign-in expired. Sign in again to check for changes.* |
| no account yet | *Sign in with a personal Microsoft account to use OneDrive.* |
| throttled | *OneDrive is busy. Try again in about n second(s).* |
| file gone remotely | *This workbook is no longer in OneDrive. The saved copy still opens; rescan it locally, or import the file again.* |
| device full | *There is not enough device storage for this workbook. Free some space and try again.* |
| not a workbook | *That file is not a valid .xlsx or .xlsm workbook, so nothing was saved.* |
| server problem | *OneDrive failed (HTTP n). Try again later.* |
| request refused | *OneDrive rejected the request.* |
| build without Azure configuration | *OneDrive sign-in is not configured in this build.* |

**Retry** is offered only where retrying can help — a dropped connection, a timeout, a throttle or a server
error. For a sign-in problem the panel goes back to **Sign in**; for a full device, a missing remote file or
a file that is not a workbook you are told what to change instead.

### 11. Sign out

*From OneDrive →* **Sign out**. This clears the Microsoft account from the app (and its token cache). It
does **not** touch your saved workbooks, their files or their caches — they keep opening exactly as before.

### 12. Delete a saved workbook

*More → Saved workbooks →* the row's remove action deletes the app's own copy, that workbook's parsed cache
and its library entry. **Nothing is deleted in OneDrive** — the remote file you imported from is untouched,
and you can import it again later.

## Three bookmark workflows




1. **Wishlist first, bookmark second** - save results to a folder, then bookmark a result. It stays
   in both places.
2. **Bookmark first, wishlist second** - bookmark a result (no folder is created), then use
   **+ Add to wishlist** and choose/create a folder.
3. **Bookmark first, add later** - restart the app, open **Wishlist > Bookmarks**, choose the
   bookmark and add it to a folder. No image/workbook/session is needed.

## Data and privacy

Offline matching, workbook editing and PaddleOCR run locally. Chrome Lens sends the selected cover to Google when you request text recognition. Opening a linked workbook can check its cloud source. Saving a copy stays local. A confirmed source update writes the whole workbook to the chosen provider.

In Plus, **Search with Google Lens** sends the cover to Google. External image search shares it with the app you choose. Catalogue searches send your query to selected, compatible providers. Opening a shortcut passes the address to your browser. Reviewing online results can load thumbnails or page metadata. Keep private images and search terms out of services you do not want to share them with.

## Troubleshooting

| Symptom | What to check |
|---|---|
| Text recognition fails | Check the cover edges and lighting. For Chrome Lens, check the connection and **Use online services**, or use PaddleOCR offline. |
| No workbook images | Check the cell range and that pictures are anchored or stored as cell notes in the worksheet you are matching. |
| Cannot add a record | Check for a visible worksheet with named headings or use a blank worksheet. Check that the original is still available and unchanged. |
| Google Books 429 | The service is limiting requests. Try Open Library or retry later. |
| A shortcut opens the browser | These providers handle the search on their own site. Copy the result link back to BCM to review it. |
| I asked for 50 results and got fewer | The limit applies after duplicates are removed. Google Books returns up to 40 and DLsite uses the first page only. |
| DLsite shows no results | Verify that DLsite Fetch and DLsite are enabled, try the work ID or Japanese title and check the provider status. Use **Open ↗** if access is blocked. |
| I cannot find the batch actions | They appear only when the list has items. Use **Select folders / Select bookmarks / Select sessions / Select items / Select results**, or long-press any row. **Done** exits. |
| A batch says "n skipped" | Those items were already in the destination, or they are read-only comparison rows. Nothing was overwritten. |
| A batch says "failed" | The write did not happen; the list is re-read from storage, so what you see is what was saved. Try again. |
| I cannot find the rename pencil on a profile | Open the folder that holds it: the pencil sits next to the bin on each result-profile row, exactly like folders. |
| Bookmarking a profile result did nothing | If the row already says **★ Bookmarked**, the work is already in `Bookmarks`; tapping again removes only the bookmark, never the profile entry. |
| Bookmark link will not save | Only `https://` URLs with a host are accepted. |

## Workbook source details

**In dev.20**, choose **Source details → Check source with Google Picker**. When the saved copy matches Drive, **Last attempt** and **Last verified** show the time of that check. If the check fails, you cancel it or the file differs, the status changes and **Last verified** keeps the previous successful time. Retry a failed or cancelled check. If the file changed, review the separate saved copy before editing.

On a saved workbook card or in the viewer, tap **Source details** for the location, link status and account information when available. **Check source** tests access and compares file contents for linked picker imports. Opening a saved entry can also check its source while the local copy opens independently. A failed check could mean lost permission, a signed-out account or a moved file.

For picker imports, **Re-link original file** lets you choose a byte-identical document if access is lost. Some providers supply only a label or temporary access. Removing the saved entry releases any document permission the app no longer needs. See [Google Drive file selection](#google-drive-file-selection) for older Drive links.

**Choosing between copies.** If two OneDrive workbooks have the same name, compare the folder shown in **Saved**. BCM keeps the parent folder name after import and a source check when OneDrive supplies a usable path. Google Picker omits the folder. When the folder is missing or both copies look alike, check the source, date and size, then use **Rename** in **Saved workbooks** to give each copy a distinct label.

For OneDrive, **Use it now** opens the imported workbook, including an already-saved result, and selects it for scanning. The OneDrive button shows the current account separately from the account associated with an older copy. Signing in to another account leaves existing links in place. For an older copy without a recorded account, sign in to the original account and choose **Confirm source account** in **Source details**. BCM verifies access before saving that association. **Choose source file to re-link** opens the OneDrive browser and checks for identical contents.

## App Website (v2.7.0)

In More > Author, choose **App Website** below **Visit GitHub Profile** to open https://blog.p2nd.online/apps/bookcover-matcher/ in your browser. The profile action still opens the author’s GitHub page. No GitHub sign-in is needed to use the app-website link.

## Plugins

In BCM Plus, **Plugins** sits next to **More**. The **Plugin Marketplace** and its five groups start enabled on a fresh install. The marketplace switch pauses all groups while keeping their individual choices. Group switches control which tools appear under **Search → Online**. Online access has a separate switch.

Use the bin and confirm **Remove** to remove a group. Restore the marketplace first if necessary, then restore the group and turn it on. Restoring a bundled plugin works offline. **Import plugin** accepts supported descriptors. See the [plugin guide](BUNDLED_PLUGINS.md) for group ordering and standalone builds.


## Reviewing a cover before saving

**Saved copy · not open** means the workbook is available locally. Tap **Open saved copy** to use it. In the record form, check the provider, filename and row. For a new record with a web source, BCM uses the existing URL field when it is editable. Otherwise BCM links the editable title without adding a column. Check the title cell address beside the source before confirming. If you close the Google account chooser, the draft stays open so you can retry the review. In **Catalogue → Table**, tap the saved title and choose **Open Link**. If neither field is editable, the form warns that the link cannot be saved.

**In dev.20**, open **Catalogue → Cards** and tap an underlined title. Check the website shown under **Source**. Choose **Open Link** to visit it or **Back** to stay in BCM. For links in a separate URL column, use **Table**.

After a confirmed update, look for **Up to date with Drive** or **Up to date with OneDrive**. BCM can show this immediately when the confirmed revision, linked file and account still match. Saving locally or receiving an incomplete confirmation leaves that status unconfirmed. If in doubt, use **Source details → Check source** before trying the update again.

In BCM Plus, choose **Pick result** and select the source under the matching preview. BCM looks for a title on that card. If there is no usable caption, an exact BASE, minne, Creema, BOOTH, Mercari Japan or Amazon Japan listing can supply the title. BCM checks the selected product ID and, for BASE, the seller’s shop. A catalogue match still takes priority. If the shop blocks access or cannot confirm the product, check the source and enter the missing title yourself. **Cancel lookup** leaves the link available for review.
