# Lume — עקרונות עיצוב

הממשק משלב דפוסי ניווט וגלריה מוכרים מ־OnePlus Photos, Google Photos ו־Apple Photos, עם זהות חזותית עצמאית. אין להשתמש בלוגואים, שמות פיצ׳רים שאינם ממומשים או מסכים מדומים של שירותי ענן.

- המדיה היא המרכז: רשת צפופה עם רווח 2dp, קיבוץ לפי ימים/חודשים/שנים וניווט בעל ארבעה יעדים קבועים.
- כותרת מסך אחת, 30sp ובמשקל מודגש. טקסט משני 12–14sp. להימנע מכותרות חוזרות.
- רקע בהיר `#FAFAFA`, כרטיס `#EFF0F5`, טקסט `#17191E`, משני `#777B86`, צבע פעולה `#405DDE`.
- במצב כהה: רקע `#101114`, כרטיס `#202127`, טקסט `#F1F2F7`, משני `#A3A6B0`, צבע פעולה `#A9B9FF`.
- פינות 18–24dp לכרטיסים וגלולות; אין להוסיף מסגרות סביב כל אזור. אייקוני קו ממשפחת GalleryIcons בלבד, ללא אימוג׳ים.
- יש להשתמש ב־WindowInsets ובהתאמה לימין־לשמאל; אין לקבע רווחים לפי טלפון מסוים.
- אלבומים: תמונת שער ריבועית, שם ומספר פריטים. אלבומים אישיים הם הפניות לקבצים; מחיקת אלבום אינה מוחקת מדיה.
- צפייה: רקע שחור, כותרת תאריך, דפדוף בהחלקה, פס תמונות ופעולות בתחתית. תמונות מאפשרות זום וגרירה.
- עריכה: תמונה/סרטון במרכז, פקדים בתחתית, ביטול ושמירת עותק בחלק העליון. הפעולה אינה משכתבת את המקור.
- ארכיון אינו כספת: יש לציין שאינו נעול; אין להציג מנעול או להבטיח הצפנה.
- פעולות מחיקה משתמשות באישור Android או בניקוי התיקיות שאושר בכלל; אין לשנות מדיניות מחיקה כחלק משינוי עיצוב.
- כל כפתור חדש חייב לבצע פעולה אמיתית. אין כפתורי AI, גיבוי או זיהוי פנים שאינם ממומשים.

## תוספות גרסה 3

- מסך הגדרות מחולק לתצוגה ותנועה, ספרייה, אחסון ושחזור ופרטיות.
- תנועת כניסה קצרה של 220ms למסך שהשתנה; אין להפעיל אותה מחדש בכל עדכון חיפוש.
- כרטיסים מגיבים בלחיצה בקנה מידה 0.975 וחוזרים לגודלם. יש לכבד את מתג האנימציות ואת מדיניות המערכת.
- מסך AI מציג מודל, תפקיד, גודל ומצב התקנה אמיתי. אין לטעון שכל יכולות AI זמינות בגלל שמודל יחיד הותקן.
- השפה: ״תגיות משוערות״, ״דמיון חזותי״ ו״הפרדת אדם״. אין להבטיח זיהוי זהויות, מחיקה גנרטיבית או חיפוש חופשי שאינם ממומשים.
- עריכת AI מציגה תצוגה מקדימה ושמירת עותק. אין לשנות מקור ואין להסיר קבצים אוטומטית לפי תוצאת מודל.

## גרסה 4: פריסה ו־Lume AI

- כפתורי כותרת בעורכים מקבלים רוחב 84–88dp, גובה מינימלי 48dp וטקסט עד שתי שורות. הכותרת מקבלת את המקום הנותר במשקל, ולא נדחפת מתחת לכפתור.
- אזור פקדי העריכה גולל וגובהו מותאם לגובה החלון. לשוניות רבות גוללות אופקית במקום להצטופף.
- יש לבדוק ב־320dp ועם טקסט מוגדל, ולא רק בתצוגת ברירת המחדל.
- Lume AI הוא מוצר אחד עם התקנה אחת. אין בורר רכיבים רגיל; אפשר לציין בתיאור הטכני שהמערכת מורכבת ממודלים ייעודיים.
- ״הפחתת בוהק״ ו״פרספקטיבה״ אינם מסומנים כ־AI. ״מילוי משוער״ ו״הרחבת שוליים״ חייבים להראות תצוגה מקדימה ולשמור עותק.
- קבוצות אנשים ומקומות מופיעות ביעדים ייעודיים. אין לתת שם אמיתי לאדם או שם עיר בלי נתון או קלט של המשתמש.

## גרסה 5 — Lume Gallery

השם הרשמי הוא **Lume Gallery** ושם מערכת הכלים הוא **Lume AI**. הלוגו הוא artwork של המשתמש; יש להשתמש במשאב brand_logo.webp המקורי ולא ליצור תחליף. BrandMark מציג את אזור האייקון בלי לשנות את הקובץ המקורי.

לבן־ערפילי `#F7F7FC`, משטח בהיר `#FFFFFF`, דיו `#201D30`, סגול פעולה `#6D52C7`. במראה כהה: רקע `#100F20`, משטח `#1C1B30`, דיו `#F4F0FF`, צבע פעולה `#BBA6F7`. טורקיז וורוד הם הדגשות מוגבלות, בעיקר לצד הכלים החכמים והלוגו.

כותרת: הלוגו מימין, שם/כותרת במשקל 1, ואז פעולות הקשר. אין להוסיף כפתור אלבום חדש גם בכותרת וגם בכותרת הסעיף. פעולות כלליות אינן צריכות להופיע בכל מסך. הניווט התחתון הוא משטח מעוגל עם מרווחים בטוחים ממחוות המערכת.

באוספים יש להציג קודם פעולות קצרות ואלבומים, ולהוריד סוגי מדיה וניהול לתחתית. אין להפוך את כל המסך לשורות גבוהות של כרטיסי כלים. עריכת תמונה/וידאו ממשיכה לשמור עותק ולכבד את הפריסות למסך צר.

## גרסה 6 — פרטיות וסידור

מצבי הארגון צריכים להיות מפורשים: ממתין להרשאות, לרכיבי AI, לטעינה או סריקה שהושלמה. אין להבטיח שעה מדויקת ל־JobScheduler. יש לשמור נתוני פנים ומיקום במכשיר ולאפשר כיבוי ואיפוס. כל חלון מדיה מכבד הגנת צילום מסך. אימות נעילה מתבצע בממשק Android בלבד, ללא טופס PIN פרטי.

## גרסה 7 — גלריה נוחה

שורות סוגי מדיה וקיבוץ תאריך חייבות לגלול אופקית לפני שפקדים חופפים. מסננים נשארים בתוך היקף האלבום; מעבר לאוסף חדש מאפס אותם. הקשה על תאריך בוחרת קבוצה וניתנת לביטול. בצופה תמונות, הקשה בודדת בלבד משנה את נראות הפקדים — לא גרירה, צביטה או לחיצה כפולה. קפיצה לתאריך פועלת על המדיה הנראית בלבד. יש לשמור נגישות של כל פעולה והגנת צילום מסך גם בבורר התאריך.

## גרסה 8 — אוספים ופרטי מדיה

אלבומים משתמשים בשלוש עמודות או בשתיים לפי בחירת המשתמש וגודל הטקסט. שערים מיושרים לראש השורה, התוויות מוגבלות לשתי שורות, ומספר הפריטים אמיתי. קטגוריות חכמות מציגות רק קבוצות בעלות תוצאות תקפות; אין דוגמאות או שמות מומצאים. יש להסביר שהקיבוץ משוער ושדורש אינדקס מקומי. במראה כהה אפשר להשתמש בשחור מוחלט עם משטחים אפורים נפרדים.

מסך פרטים הוא גיליון גולל שגובהו מוגבל, עם כותרת וסגירה קבועות. יש לקרוא EXIF ונתוני וידאו מחוץ לתהליכון הראשי, להציג רק שדות זמינים, ולהחיל את מדיניות הגנת צילום המסך. אין לכלול במאגר הקוד הקלטות מסך פרטיות, תמונות פנים, מיקומים או דוגמאות שנלקחו ממדיה אישית של המשתמש.

## גרסה 9 — זיכרונות ויצירה מקומית

רצועת זיכרונות חייבת להסתמך על תאריכים אמיתיים בלבד. כאשר יש כרטיס יחיד הוא מנצל את רוחב השורה; אין כרטיסי דוגמה, זהויות או שמות אירועים מומצאים. יש להחריג ארכיון ותאריכים עתידיים ולאפשר כיבוי. קיצורים מוצמדים ניתנים לבחירה מפורשת, עד שישה, ללא יעד שאינו ממומש.

יצירת קולאז׳ מציגה מקדימה, בחירות מודגשות ופקדים גוללים במסך צר. יצוא תמיד יוצר עותק חדש; יש להסביר את חיתוך המילוי ואת גבולות הרזולוציה. חלון העורך מכבד הגנת צילום מסך. יש לשחרר תמונות ועובדי רקע בסגירה בלי למחזר תמונות בזמן יצוא פעיל. אין לשלב משירותי ענן, תמונות פרטיות מהקלטות או סמלי ספקים אחרים.


## v10 interaction rules

- Settings actions use a rounded tonal icon container, wrapped label, and trailing affordance. Toggle rows reserve independent space for a 64×48dp switch; never place lengthy text inside the native Switch.
- Viewer actions retain five equal-width cells, two-line labels and 48dp or larger targets. Hidden filmstrip and gesture hint stay hidden when controls are restored.
- Swipe-up details must reject zoomed, horizontal, canceled and multi-touch gestures. Explicit details remains accessible.
- All collection tools remain reachable from the overflow menu regardless of section visibility. Visibility settings must never erase albums, indexes, media or cleanup rules.
- Metadata is read-only, local and asynchronous. Display only available fields; do not invent location/camera/HDR information. Clipboard writes require a tap and sensitive-content marking.


## v11 rules (override earlier screenshot/network defaults)

Regular gallery windows allow capture; only the isolated vault and credential gate force FLAG_SECURE. A vault must not reuse archive labels or imply that copying media hides the originals. Use Android device-password UI, never a fake password form. Vault dialogs are secure before their first frame and must close when the vault locks.

City/country lookup may use Android's network geocoder. Explain this in settings and location details, support opt-out, never invent a city, and never launch external maps without a tap. Preserve explicit user-supplied place names and group membership.

Pinch density changes must keep the current scroll anchor and saved column preference. Recycled thumbnail cells remain square, date headers span the current column count, and a multi-touch gesture must not select a thumbnail. Keep the manual density setting available.


## v12 interaction rules

- Photo/video/subject studios share StudioUI controls, large hit areas, a clear close icon and a primary copy-export action. Popup sheets retain caller callbacks; narrow action bars stack instead of colliding. Dark studio options use a dark dialog theme.
- Favorite state must change icon fill, color, selected accessibility state and persisted membership immediately.
- Grid density and month/year overview are distinct presentations. Calendar covers/counts derive from the filtered scope; tapping moves toward real dates. Keep settings alternatives to pinch gestures and preserve date navigation/selection.
- Maps stay inside Lume. Keep attribution visible, fetch only the visible viewport, disclose network region requests and support map-network opt-out. Marker data/photos remain local. Do not navigate to an external map app.
- Subject extraction always requires a preview with erase/restore controls before save/share. Disclose touching-person limits. A transparent PNG is an importable sticker asset, not a promise of native WhatsApp sticker delivery.
- Automatic people grouping remains opt-out, incremental and local. Honor existing charging choices and battery limits; never claim that unknown personal names or perfect identities are inferred.


## v13 photo viewport rules — take precedence over earlier fixed toolbars

- The photo feed owns its optional chrome as a full-span RecyclerView item. Never mount memory carousels or multiple filter rows above the weighted photo list. Default memory UI is a single expand action; expanded content must also scroll away.
- Keep one 48dp control row with a filter sheet, date jump and optional memory toggle. Filters/grouping remain in the title overflow after chrome scrolls offscreen. Do not remove capabilities to reduce visual clutter.
- Reference pinch presents all photos in 2/3/5-column grids, 9-column month mosaics and 15-column year mosaics. Do not automatically replace these with cover cards. Cover-card modes remain explicit alternatives.
- Pinch feedback transforms drawing, not touch coordinates or view alpha. Preserve the focused photo vertically, morph stable cells toward their new bounds, cancel stale morphs during recycling and honor reduced motion.
- Dense grids use smaller thumbnail requests; cancel stale requests and upgrade quality when zooming in. Never overwrite a larger cached image with a late compact result. Keep all date/group/filter membership based on original media.
- First-video styling uses a restrained black photo background, compact header/dock and minimal borders. Preserve an explicitly chosen light/system theme. Never commit reference frames or private media.


## Editor contracts (v14)

Use one recipe snapshot for preview, undo and export. Photo marks use normalized coordinates. Save copies; never overwrite sources. Keep top-level save/close and undo reachable; tool groups scroll horizontally and controls vertically with 48dp targets. Surface expensive AI operations as busy/cancellable, require explicit model setup and show errors. AI results create a bounded checkpoint; do not retain unlimited full-resolution bitmaps. Do not advertise temporal video AI from single-frame inference. Video speed must alter both video timestamps and audio timing during export, with the same speed/pitch choice in playback. Caption, crop and color changes must be exported through Media3, not just painted over the preview UI. Use app-private temporary inputs and remove old files; never commit private media or signing material.


## v15 layout rules

Editor slider titles and value badges share a card, with at least 48dp slider height and spacing between cards. Use two choice columns on narrow screens or enlarged text. Preserve horizontal category scrolling. Subject extraction corrections must be undoable, with a bounded history, variable brush size and clear reselection mode. Keep mask controls in a scroll area rather than squeezing the preview away. Map uses full-screen canvas with floating title and a bottom selected-photo card; map attribution stays visible. Media details link to the in-app map with a prominent card when GPS is available, without loading map tiles inside details. No external map launch or live device location is implied.

Keep subject save/share actions pinned below the independently scrollable correction controls. Collection-map initial centering must also respect current scope and archive visibility.



## Recycle bin contracts (v17)

Default to the device MediaStore trash, with a separate, explicitly labelled cleanup-backup tab. Keep restore/permanent-delete actions pinned, use accessible selection controls, and show source filenames/expiry instead of fictional deletion state. Never optimistically hide a file as proof of deletion. Verify Android state after consent; cancellation or unknown state is not success. Permanent deletion must have an explicit confirmation. Preserve existing backup data and explain that deleting a backup cannot delete another source copy. Refresh from provider changes, preserve pending consent across recreation, and pause video previews in the background. Do not introduce a second application ID for ordinary updates.
