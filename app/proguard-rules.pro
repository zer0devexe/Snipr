# Reglas mínimas de R8/ProGuard para Snipr (sin dependencias externas)

# Conservar componentes Android declarados en AndroidManifest.xml
-keep public class com.radarchollos.MainActivity
-keep public class com.radarchollos.RadarService
-keep public class com.radarchollos.BootReceiver

# Conservar constructores estándar de vistas personalizadas
-keepclassmembers class com.radarchollos.ui.** extends android.view.View {
    public <init>(android.content.Context);
    public <init>(android.content.Context, android.util.AttributeSet);
    public <init>(android.content.Context, android.util.AttributeSet, int);
}

# Trazas legibles en caso de crash
-keepattributes SourceFile,LineNumberTable
