import fs from 'node:fs';
import path from 'node:path';

const androidRoot = path.resolve('android');
const appRoot = path.join(androidRoot, 'app');
const javaPkgDir = path.join(appRoot, 'src/main/java/it/claudio/salvadaclaudio');
const resDir = path.join(appRoot, 'src/main/res');

if (!fs.existsSync(appRoot)) {
  throw new Error('android/app non trovato. Esegui prima: npx cap add android');
}

// 1. Copy custom native Java classes (MainActivity + Biometric/Share Plugin + NotificationListenerService)
fs.mkdirSync(javaPkgDir, { recursive: true });
for (const fname of ['MainActivity.java', 'PaymentNotificationService.java', 'SalvadaclaudioPlugin.java', 'SalvadaclaudioWidgetProvider.java']) {
  fs.copyFileSync(path.resolve('native-android', fname), path.join(javaPkgDir, fname));
  console.log(`✅ Installed native Java: ${fname}`);
}

// 2. Patch android/app/build.gradle -> add androidx.biometric:biometric:1.1.0
const gradlePath = path.join(appRoot, 'build.gradle');
let gradle = fs.readFileSync(gradlePath, 'utf8');
if (!gradle.includes('androidx.biometric:biometric')) {
  gradle = gradle.replace(
    /dependencies\s*\{/,
    'dependencies {\n    implementation "androidx.biometric:biometric:1.1.0"'
  );
  fs.writeFileSync(gradlePath, gradle, 'utf8');
  console.log('✅ Added androidx.biometric:biometric:1.1.0 to app/build.gradle');
}

// 3. Patch AndroidManifest.xml -> USE_BIOMETRIC + PaymentNotificationService
const manifestPath = path.join(appRoot, 'src/main/AndroidManifest.xml');
let manifest = fs.readFileSync(manifestPath, 'utf8');
if (!manifest.includes('android.permission.USE_BIOMETRIC')) {
  manifest = manifest.replace(
    '<uses-permission android:name="android.permission.INTERNET" />',
    '<uses-permission android:name="android.permission.INTERNET" />\n    <uses-permission android:name="android.permission.USE_BIOMETRIC" />'
  );
}
if (!manifest.includes('PaymentNotificationService')) {
  const serviceXml = `
        <service
            android:name=".PaymentNotificationService"
            android:label="Salvadaclaudio Pagamenti"
            android:permission="android.permission.BIND_NOTIFICATION_LISTENER_SERVICE"
            android:exported="true">
            <intent-filter>
                <action android:name="android.service.notification.NotificationListenerService" />
            </intent-filter>
        </service>
    </application>`;
  manifest = manifest.replace('</application>', serviceXml);
}
if (!manifest.includes('android:resizeableActivity')) {
  manifest = manifest.replace('<application', '<application android:resizeableActivity="true"');
}

// 3b. Register Home Screen AppWidget receiver in AndroidManifest.xml
if (!manifest.includes('SalvadaclaudioWidgetProvider')) {
  const widgetXml = `
        <receiver
            android:name=".SalvadaclaudioWidgetProvider"
            android:label="Salvadaclaudio"
            android:exported="true">
            <intent-filter>
                <action android:name="android.appwidget.action.APPWIDGET_UPDATE" />
            </intent-filter>
            <meta-data
                android:name="android.appwidget.provider"
                android:resource="@xml/salvadaclaudio_widget_info" />
        </receiver>
    </application>`;
  manifest = manifest.replace('</application>', widgetXml);
}

fs.writeFileSync(manifestPath, manifest, 'utf8');
console.log('✅ Patched AndroidManifest.xml (USE_BIOMETRIC + PaymentNotificationService)');

// 4. Ensure file_paths.xml exposes cache-path for native JSON/CSV export sharing
const xmlDir = path.join(resDir, 'xml');
fs.mkdirSync(xmlDir, { recursive: true });
const filePathsXml = path.join(xmlDir, 'file_paths.xml');
const fpContent = `<?xml version="1.0" encoding="utf-8"?>
<paths xmlns:android="http://schemas.android.com/apk/res/android">
    <external-path name="my_images" path="." />
    <cache-path name="my_cache_images" path="." />
</paths>
`;
fs.writeFileSync(filePathsXml, fpContent, 'utf8');
console.log('✅ Verified res/xml/file_paths.xml');

// 5. Copy pre-generated crisp mipmap icons & dark AMOLED splash screen
const buckets = ['mipmap-mdpi', 'mipmap-hdpi', 'mipmap-xhdpi', 'mipmap-xxhdpi', 'mipmap-xxxhdpi'];
for (const b of buckets) {
  const dstDir = path.join(resDir, b);
  fs.mkdirSync(dstDir, { recursive: true });
  for (const fn of ['ic_launcher.png', 'ic_launcher_round.png', 'ic_launcher_foreground.png']) {
    const src = path.resolve('assets', b, fn);
    if (fs.existsSync(src)) fs.copyFileSync(src, path.join(dstDir, fn));
  }
}
const drawableDir = path.join(resDir, 'drawable');
fs.mkdirSync(drawableDir, { recursive: true });
fs.copyFileSync(path.resolve('assets/drawable/splash.png'), path.join(drawableDir, 'splash.png'));
console.log('✅ Copied launcher icons (mdpi..xxxhdpi) & dark AMOLED splash');

// 6. Set dark adaptive icon background & dark startup theme (#090D16)
const valuesDir = path.join(resDir, 'values');
fs.mkdirSync(valuesDir, { recursive: true });
const bgPath = path.join(valuesDir, 'ic_launcher_background.xml');
fs.writeFileSync(bgPath, `<?xml version="1.0" encoding="utf-8"?>\n<resources>\n    <color name="ic_launcher_background">#090D16</color>\n</resources>\n`, 'utf8');

const colorsPath = path.join(valuesDir, 'colors.xml');
if (fs.existsSync(colorsPath)) {
  let c = fs.readFileSync(colorsPath, 'utf8');
  c = c.replace(/#3F51B5|#303F9F|#FF4081/gi, '#090D16');
  fs.writeFileSync(colorsPath, c, 'utf8');
}
console.log('✅ Applied AMOLED #090D16 icon background & theme colors');


// 7. Create Home Screen Widget layout, drawables & provider metadata XML
const layoutDir = path.join(resDir, 'layout');
fs.mkdirSync(layoutDir, { recursive: true });
fs.writeFileSync(path.join(drawableDir, 'widget_bg.xml'), `<?xml version="1.0" encoding="utf-8"?>
<shape xmlns:android="http://schemas.android.com/apk/res/android" android:shape="rectangle">
    <solid android:color="#111827" />
    <corners android:radius="20dp" />
    <stroke android:width="1dp" android:color="#1F2B40" />
</shape>
`, 'utf8');

fs.writeFileSync(path.join(drawableDir, 'widget_btn_bg.xml'), `<?xml version="1.0" encoding="utf-8"?>
<shape xmlns:android="http://schemas.android.com/apk/res/android" android:shape="rectangle">
    <gradient android:startColor="#10B981" android:endColor="#6366F1" android:angle="0" />
    <corners android:radius="12dp" />
</shape>
`, 'utf8');

fs.writeFileSync(path.join(layoutDir, 'widget_salvadaclaudio.xml'), `<?xml version="1.0" encoding="utf-8"?>
<LinearLayout xmlns:android="http://schemas.android.com/apk/res/android"
    android:id="@+id/widget_root"
    android:layout_width="match_parent"
    android:layout_height="match_parent"
    android:background="@drawable/widget_bg"
    android:orientation="horizontal"
    android:gravity="center_vertical"
    android:padding="14dp">

    <LinearLayout
        android:layout_width="0dp"
        android:layout_height="wrap_content"
        android:layout_weight="1"
        android:orientation="vertical">

        <TextView
            android:id="@+id/w_lbl_month"
            android:layout_width="wrap_content"
            android:layout_height="wrap_content"
            android:text="Salvadaclaudio"
            android:textColor="#94A3B8"
            android:textSize="11sp"
            android:textStyle="bold" />

        <TextView
            android:id="@+id/w_net_worth"
            android:layout_width="wrap_content"
            android:layout_height="wrap_content"
            android:text="— €"
            android:textColor="#10B981"
            android:textSize="21sp"
            android:textStyle="bold"
            android:layout_marginTop="2dp" />

        <TextView
            android:id="@+id/w_month_exp"
            android:layout_width="wrap_content"
            android:layout_height="wrap_content"
            android:text="Spese: — €"
            android:textColor="#FDA4AF"
            android:textSize="12sp"
            android:textStyle="bold"
            android:layout_marginTop="2dp" />
    </LinearLayout>

    <TextView
        android:id="@+id/w_btn_add"
        android:layout_width="wrap_content"
        android:layout_height="wrap_content"
        android:background="@drawable/widget_btn_bg"
        android:paddingLeft="14dp"
        android:paddingRight="14dp"
        android:paddingTop="10dp"
        android:paddingBottom="10dp"
        android:text="+ Spesa"
        android:textColor="#FFFFFF"
        android:textSize="13sp"
        android:textStyle="bold"
        android:layout_marginStart="10dp" />
</LinearLayout>
`, 'utf8');

fs.writeFileSync(path.join(xmlDir, 'salvadaclaudio_widget_info.xml'), `<?xml version="1.0" encoding="utf-8"?>
<appwidget-provider xmlns:android="http://schemas.android.com/apk/res/android"
    android:minWidth="250dp"
    android:minHeight="84dp"
    android:targetCellWidth="4"
    android:targetCellHeight="1"
    android:resizeMode="horizontal|vertical"
    android:updatePeriodMillis="1800000"
    android:initialLayout="@layout/widget_salvadaclaudio"
    android:widgetCategory="home_screen" />
`, 'utf8');
console.log('✅ Installed Home Screen Widget (layout, drawables & AppWidgetProvider)');
