# Preserve zero-argument constructors of Glance ActionCallback classes under R8
-keep class * implements androidx.glance.appwidget.action.ActionCallback {
    public <init>();
}
