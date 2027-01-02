# OnTheWay

A native Android app (Kotlin, Jetpack Compose) that finds shipments and store orders in your Gmail and
tracks them in one place, using Ship24 or 17TRACK. Everything stays on your phone: there is no server.
Hebrew (right-to-left) and English UI.

**[Download the APK](https://github.com/tomerstern/OnTheWay/releases/latest)** (Android 8.0 or later). It works
from text messages, Gmail and manual adding, with an optional tracking API key. Google has not verified the app
yet, so it shows a warning when you connect Gmail and limits how many new people can connect. The
[privacy policy](https://tomerstern.github.io/ontheway/privacy.html) explains what the app reads. The setup guide
below is in Hebrew, and the full specification is in [SPEC.md](SPEC.md) (English).

---

אפליקציית אנדרואיד אישית שסורקת תיבת Gmail, מזהה מספרי מעקב למשלוחים, ועוקבת אחריהם דרך
Ship24 או 17TRACK. כל הנתונים נשמרים מקומית במכשיר (Room) - אין שרת, ואין שיתוף נתונים בין
משתמשים. למפרט המלא ראו `SPEC.md`.

## הורדה והתקנה בלי לבנות

1. בטלפון, היכנסו ל[עמוד ההורדה](https://github.com/tomerstern/OnTheWay/releases/latest) והורידו את קובץ ה-APK
   (אנדרואיד 8.0 ומעלה).
2. פתחו את הקובץ, ואשרו לדפדפן להתקין אפליקציות אם הטלפון מבקש.
3. אפשר לחבר Gmail או לבחור "המשך בלי Gmail". גוגל עוד לא אימתה את האפליקציה, ולכן בחיבור תופיע אזהרה, ויש
   מגבלה על מספר האנשים החדשים שיכולים להתחבר. מה האפליקציה קוראת מוסבר
   ב[מדיניות הפרטיות](https://tomerstern.github.io/ontheway/privacy.html).
4. אם הטלפון חוסם את ההרשאה לקריאת הודעות SMS: הגדרות הטלפון → אפליקציות → on the way → תפריט שלוש הנקודות →
   "אישור הגדרות מוגבלות", ואז להפעיל שוב.

## בנייה עצמית

מדריך זה מסביר איך לבנות את הפרויקט, להגדיר גישה ל-Gmail דרך Google Cloud, להתקין על הטלפון
(כולל ניפוי שגיאות אלחוטי), ואיך להזין מפתח API לספק המעקב.

## דרישות מקדימות

- **Android Studio** (כולל JDK מובנה - אין צורך להתקין JDK בנפרד).
- **טלפון אנדרואיד** עם גרסה 8.0 (API 26) ומעלה, עם חשבון Gmail שאליו רוצים לחבר את האפליקציה.
- חיבור אינטרנט בזמן הבנייה (Gradle מוריד תלויות).

## שלב 1: הגדרת Google Cloud (גישה ל-Gmail)

האפליקציה צריכה "לקרוא" את תיבת הדואר שלכם, ולשם כך נדרש פרויקט Google Cloud משלכם עם הרשאת
גישה ל-Gmail API. זה חד-פעמי.

1. **צרו פרויקט**: היכנסו ל-[Google Cloud Console](https://console.cloud.google.com/), ובתפריט
   העליון צרו פרויקט חדש (New Project). תנו לו שם כלשהו, למשל "OnTheWay".
2. **הפעילו את Gmail API**: בתפריט הצד, "APIs & Services" → "Library", חפשו "Gmail API" ולחצו
   Enable.
3. **הגדירו את מסך הסכמת ה-OAuth** (OAuth consent screen):
   - סוג משתמש (User type): **External**.
   - מלאו שם אפליקציה, אימייל תמיכה, ופרטי יצירת קשר - אפשר למלא את כתובת ה-Gmail שלכם בכולם.
   - בשלב ה-Scopes, הוסיפו את ההרשאה `.../auth/gmail.readonly` (חיפוש "Gmail API" ברשימה יציג
     אותה).
   - בשלב Test users, **הוסיפו את כתובת ה-Gmail שלכם** (זו שהאפליקציה תסרוק). כל עוד האפליקציה
     נשארת במצב "Testing" (לא פורסמה), רק משתמשי הבדיקה שהוספתם יכולים להתחבר - זה בדיוק מה
     שרוצים לאפליקציה אישית, ואין צורך בתהליך האימות (verification) הארוך של גוגל לאפליקציות
     ציבוריות.
4. **צרו Client ID מסוג Web application**:
   - "APIs & Services" → "Credentials" → "Create Credentials" → "OAuth client ID".
   - Application type: **Web application**. שם כלשהו, אין צורך ב-redirect URI.
   - לאחר היצירה, העתיקו את ה-**Client ID** (נראה כמו
     `123456789-abc...apps.googleusercontent.com`) - זה ישמש כ-`GOOGLE_WEB_CLIENT_ID` בהמשך.
5. **צרו Client ID מסוג Android**:
   - שוב "Create Credentials" → "OAuth client ID", הפעם Application type: **Android**.
   - Package name: `com.tomer.ontheway`.
   - SHA-1 certificate fingerprint: קבלו אותו מהפרויקט עצמו (ראו שלב 2 למטה, `gradlew signingReport`)
     ותדביקו כאן. אין צורך לשמור את ה-Client ID הזה בשום מקום - גוגל רק משתמשת בו כדי לוודא
     שהבקשה אכן מגיעה מהאפליקציה שלכם (לפי חתימת החבילה), ברקע, אוטומטית.

## שלב 2: שיבוט ובנייה

1. שבטו/העתיקו את הפרויקט למחשב, ופתחו אותו ב-Android Studio (או עבדו משורת הפקודה).
2. **קבלו את טביעת האצבע SHA-1** של מפתח החתימה שלכם (נדרש לשלב 1.5 למעלה) - משורת הפקודה
   בתיקיית הפרויקט:

   ```
   .\gradlew.bat signingReport
   ```

   חפשו בפלט את הבלוק של `Variant: debug` ואת השורה `SHA1: ...`.

3. **צרו/ערכו את `local.properties`** בשורש הפרויקט (קובץ זה לא נכנס ל-git - הוא אישי לכל מכשיר):

   ```properties
   sdk.dir=C\:/Users/<your-username>/AppData/Local/Android/Sdk
   GOOGLE_WEB_CLIENT_ID=<ה-Client ID מסוג Web מהשלב הקודם>
   ```

   שימו לב: גם ב-`/` וגם ב-`\:` (הנקודתיים אחרי אות הכונן escaped) - אחרת בדיקת ה-lint של
   הפרויקט תיכשל.

4. **בנו את הפרויקט**:

   ```
   $env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr"
   .\gradlew.bat build
   ```

   (יש להגדיר `JAVA_HOME` לכל הרצה חדשה של PowerShell, כי אין JDK אחר מותקן ב-PATH - זהו ה-JBR
   המובנה בתוך Android Studio.)

## שלב 3: חיבור הטלפון

### אופציה א': כבל USB

1. בטלפון: הגדרות → אודות הטלפון → הקישו 7 פעמים על "מספר build" עד שמופיעה הודעה שמצב מפתחים
   הופעל.
2. הגדרות → אפשרויות למפתחים → הפעילו "ניפוי שגיאות USB" (USB debugging).
3. חברו את הטלפון למחשב בכבל, ואשרו בטלפון את בקשת ההרשאה שתופיע ("Allow USB debugging?").
4. ודאו שהמכשיר מזוהה: `adb devices` (יש להוסיף את `platform-tools` ל-PATH, בד"כ
   `%LOCALAPPDATA%\Android\Sdk\platform-tools`).

### אופציה ב': ניפוי שגיאות אלחוטי (Wireless debugging, אנדרואיד 11+)

שימושי כדי לא להיות תלויים בכבל:

1. הפעילו מצב מפתחים כמו באופציה א' (סעיף 1).
2. הגדרות → אפשרויות למפתחים → הפעילו "ניפוי שגיאות אלחוטי" (Wireless debugging).
3. היכנסו למסך "ניפוי שגיאות אלחוטי" ובחרו "התאם מכשיר עם קוד התאמה" (Pair device with pairing
   code). יוצג קוד בן 6 ספרות, וכתובת IP:פורט ל-pairing.
4. במחשב, בתיקיית הפרויקט:

   ```
   adb pair <IP>:<פורט ה-pairing>
   ```

   יבקש את הקוד בן 6 הספרות - הקלידו אותו.

5. לאחר ההתאמה, התחברו לכתובת ולפורט **הראשיים** שמוצגים במסך "ניפוי שגיאות אלחוטי" הראשי (שונים
   מהפורט של ה-pairing):

   ```
   adb connect <IP>:<פורט>
   ```

6. ודאו חיבור: `adb devices` אמור להציג את המכשיר כ-`device` (לא `unauthorized`/`offline`).

### התקנה

לאחר שהמכשיר מחובר (USB או אלחוטי), מכל תיקיית הפרויקט:

```
$env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr"
.\gradlew.bat installDebug
```

או פשוט לחצו "Run" ב-Android Studio עם המכשיר נבחר מהרשימה.

## שלב 4: הפעלה ראשונית וחיבור ל-Gmail

בפתיחה הראשונה של האפליקציה יופיע אשף הכנסה (onboarding) בן 4 שלבים. אפשר לדלג על כל שלב:

1. הפעלת סריקת הודעות SMS.
2. התחברות עם חשבון Google (אפשר גם לבחור "המשך בלי Gmail" ולחבר אותו אחר כך בהגדרות) - ודאו שזו אותה כתובת שהוספתם כ-test user בשלב 1. אחריה מופיע אישור הגישה ל-Gmail (קריאה בלבד - `gmail.readonly`).
3. פעילות ברקע בלי הגבלת סוללה, והתראות.
4. הזנת מפתח API לספק מעקב (ניתן גם לדלג ולהזין מאוחר יותר במסך ההגדרות).

## שלב 5: הזנת מפתח API לספק מעקב (Ship24 / 17TRACK)

האפליקציה תומכת בשני ספקי מעקב חלופים - Ship24 (ברירת מחדל) ו-17TRACK - ניתן לעבור ביניהם
במסך **הגדרות** (הגדרות → "ספק מעקב").

1. **Ship24**: היכנסו ל-[ship24.com](https://www.ship24.com/), צרו חשבון, ואתרו את מפתח ה-API
   באזור הניהול (Dashboard) של החשבון, תחת ניהול מפתחות API.
2. **17TRACK**: היכנסו ל-[17track.net](https://www.17track.net/), צרו חשבון, ובלוח הבקרה אתרו את
   מפתח ה-API (API Key) תחת הגדרות החשבון/API.
3. בתוך האפליקציה: הגדרות → בחרו את הספק הרצוי (Ship24 / 17TRACK) → הדביקו את המפתח בשדה
   "מפתח API" → "שמור מפתח".

כל מספר מעקב שכבר נרשם אצל ספק מסוים ימשיך להיבדק מול אותו ספק גם אם תחליפו ספק פעיל בהגדרות
בעתיד - ההחלפה משפיעה רק על מספרי מעקב חדשים.

## פתרון בעיות נפוצות

- **"Sign in failed" / המשתמש לא מופיע באשף ההתחברות**: ודאו שהוספתם את כתובת ה-Gmail כ-test
  user במסך הסכמת ה-OAuth (שלב 1.3), ושה-`GOOGLE_WEB_CLIENT_ID` ב-`local.properties` תואם ל-
  Client ID מסוג Web (לא Android).
- **כשלון גישה ל-Gmail לאחר התחברות מוצלחת**: לרוב בגלל SHA-1 שגוי/חסר ב-Client ID מסוג Android
  (שלב 1.5) - ודאו שהרצתם `gradlew signingReport` ושה-SHA-1 תואם למפתח שחתם את ה-APK המותקן
  בפועל (debug build = מפתח debug).
- **`lintDebug` נכשל על `local.properties`**: בדקו שה-`sdk.dir` כתוב עם `\:` ו-`/` (ראו שלב 2.3).
- **שגיאת build חוזרת מסוג `Number of loaded files in snapshots differs`**: תקלת cache זמנית של
  Gradle/KSP, לא קשורה לקוד - מתוקנת ע"י `gradlew clean build`.

## רישיון

הקוד מופץ תחת רישיון MIT (ראו [LICENSE](LICENSE)). הגופנים Heebo ו-Inter שבתיקייה
`core/ui/src/main/res/font` מופצים תחת [SIL Open Font License 1.1](https://openfontlicense.org/).
שמות החנויות וחברות השילוח שייכים לבעליהם, והאפליקציה אינה קשורה אליהם.
