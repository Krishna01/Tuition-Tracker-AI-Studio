# Project-specific R8 / ProGuard rules for Tuition Tracker

# Preserve line numbers for readable Play Console crash stack traces,
# while hiding original source file names.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# Required for Firestore reflection, Kotlin metadata, and annotations.
-keepattributes Signature,*Annotation*,InnerClasses,EnclosingMethod

# Keep @Keep annotated classes and members (all Firestore models in Data.kt).
-keep @androidx.annotation.Keep class * { *; }
-keepclassmembers class * {
    @androidx.annotation.Keep *;
}

# Explicit keep for Firestore model classes and their public fields/getters/setters.
-keepclassmembers class com.example.User { *; }
-keepclassmembers class com.example.FeeChange { *; }
-keepclassmembers class com.example.Student { *; }
-keepclassmembers class com.example.Attendance { *; }
-keepclassmembers class com.example.Payment { *; }
-keepclassmembers class com.example.Homework { *; }
-keepclassmembers class com.example.Announcement { *; }
-keepclassmembers class com.example.UpiSettings { *; }
-keepclassmembers class com.example.PaymentClaim { *; }
-keepclassmembers class com.example.ChatMessage { *; }
-keepclassmembers class com.example.Chat { *; }
-keepclassmembers class com.example.Presence { *; }
-keepclassmembers class com.example.Holiday { *; }
-keepclassmembers class com.example.ProgressRecord { *; }

# Keep Firestore DocumentId / Exclude / IgnoreExtraProperties annotations intact.
-keep class com.google.firebase.firestore.** { *; }
-keepclassmembers class * {
    @com.google.firebase.firestore.DocumentId *;
    @com.google.firebase.firestore.Exclude *;
    @com.google.firebase.firestore.PropertyName *;
}

# Jetpack Credential Manager & Google Identity Services (reflective provider lookup).
-keep class androidx.credentials.** { *; }
-keep class com.google.android.libraries.identity.googleid.** { *; }

# WorkManager workers instantiated reflectively by WorkerFactory.
-keep class * extends androidx.work.ListenableWorker {
    public <init>(android.content.Context, androidx.work.WorkerParameters);
}
-keep class com.example.NotificationWorker { *; }
