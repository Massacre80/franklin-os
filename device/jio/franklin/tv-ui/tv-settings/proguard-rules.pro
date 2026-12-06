# Keep privileged Bluetooth reflection calls in FranklinBluetoothController
-keep class android.bluetooth.** { *; }
-keepclassmembers class com.jio.franklin.ui.bluetooth.FranklinBluetoothController { *; }
-dontwarn android.bluetooth.**
