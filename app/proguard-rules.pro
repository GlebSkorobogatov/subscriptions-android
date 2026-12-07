# WorkManager persists this class name in WorkSpec rows across app updates.
# Keep the class and its name while allowing R8 to optimize its implementation.
-keep,allowoptimization class com.glebskorobogatov.subscriptiontracker.background.ReminderWorker
