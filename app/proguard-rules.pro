# 保留 Retrofit 接口签名（反射泛型）
-keepattributes Signature, InnerClasses, EnclosingMethod
-keepattributes RuntimeVisibleAnnotations, RuntimeVisibleParameterAnnotations

-keep,allowobfuscation,allowshrinking interface retrofit2.Call
-keep,allowobfuscation,allowshrinking class retrofit2.Response
-keep,allowobfuscation,allowshrinking class kotlin.coroutines.Continuation

# Retrofit 接口方法（动态代理反射）
-keep interface com.water.pure.data.WaterApi { *; }

# Gson TypeToken 与容错适配器
-keep class * extends com.google.gson.reflect.TypeToken
-keep public class * implements com.google.gson.TypeAdapterFactory

# 仅保留 Gson 反射读写的 DTO 与本地持久化模型，
# 允许 TokenStore / WaterRepository / SettlementGate 等业务类正常混淆与裁剪
-keep class com.water.pure.data.ApiEnvelope { *; }
-keep class com.water.pure.data.EmptyData { *; }
-keep class com.water.pure.data.LoginData { *; }
-keep class com.water.pure.data.DeviceItem { *; }
-keep class com.water.pure.data.BalanceData { *; }
-keep class com.water.pure.data.SkuData { *; }
-keep class com.water.pure.data.ImeiData { *; }
-keep class com.water.pure.data.UnlockData { *; }
-keep class com.water.pure.data.SyncData { *; }
-keep class com.water.pure.data.AfterPayCreatingData { *; }
-keep class com.water.pure.data.OrderDetailData { *; }
-keep class com.water.pure.data.TradeOrderItem { *; }
-keep class com.water.pure.data.PromotionItem { *; }
-keep class com.water.pure.data.PromotionSummary { *; }
-keep class com.water.pure.data.OrderRecord { *; }
-keep class com.water.pure.data.PourSession { *; }
-keep class com.water.pure.data.PourSession$Phase { *; }
-keep class com.water.pure.data.ScanData { *; }
-keep class com.water.pure.data.OrderSummary { *; }

# 移除线上日志（安全加固：杜绝 Token 落入 logcat）
-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
    public static int i(...);
    public static int w(...);
    public static int e(...);
}

# Keystore 加密改为自实现后，已不依赖 Tink / security-crypto。
# 保留少量防御性规则，兼容未来的库升级。
-dontwarn javax.annotation.**
-dontwarn sun.misc.**

# ZXing 扫码库：内部存在反射调用（相机参数、预览回调），
# 且该 AAR 没有自带 consumer proguard 规则。
# release 包无法在构建期验证运行时行为，因此整体保留类名与成员，
# 换取「扫码一定可用」的确定性（体积代价约几百 KB）。
-keep class com.journeyapps.barcodescanner.** { *; }
-keep class com.google.zxing.** { *; }
-dontwarn com.journeyapps.barcodescanner.**
-dontwarn com.google.zxing.**
