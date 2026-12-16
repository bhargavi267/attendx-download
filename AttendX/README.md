# AttendX — Android attendance tracker

This is a native, offline-first Android starter project.

## Included
- Semester name, dates and attendance target setup
- Subject creation
- Repeating Monday–Sunday timetable
- One attendance notification at each class end
- Present / Absent notification actions
- Local SQLite storage
- Overall and subject-wise attendance dashboard
- Re-schedules weekly reminders after device reboot

## Build an APK
1. Install Android Studio (current stable) on a computer.
2. Open this `AttendX` folder in Android Studio.
3. Allow Gradle sync and install the Android SDK Platform 35 if prompted.
4. Choose **Build > Build Bundle(s) / APK(s) > Build APK(s)**.
5. The debug APK will be under `app/build/outputs/apk/debug/app-debug.apk`.
6. Install it on your Android phone and allow notifications.

## Important notes
- The project targets Android 15 (API 35), minimum Android 8.0 (API 26).
- The reminder uses Android's inexact `setAndAllowWhileIdle` alarm for compatibility. Android may delay notifications under battery-saving conditions.
- Notification permission must be granted on Android 13+.
- Attendance is recorded only after the user taps Present or Absent. Unanswered notifications remain unmarked; they are not silently counted as absences.
- This starter version has no cloud sync, login, ads, or analytics.
- Semester dates and target are saved as settings; this starter does not yet automatically suppress timetable reminders outside the semester date range.
