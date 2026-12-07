package com.water.pure.data

/**
 * 服务端接口常量。
 *
 * 说明：胖乖生活官方 App 的接口协议并非公开文档，此处参数来自开源社区的抓包分析。
 * 客户端只做「读取自己账号数据 + 启动自己已绑定的设备」，不包含任何越权操作。
 *
 * ───────────────────────── 兼容性伪装（重要） ─────────────────────────
 * 下面三项是为了让服务端把我们当成官方客户端而保留的「伪装值」：
 *  - [PHONE_BRAND]：声明为 Redmi，与官方 Android 客户端一致；
 *  - [USER_AGENT]：声明为 okhttp/3.14.9；
 *  - [VERSION]：协议版本号，官方已到 1.60.x，这里停留在已验证可用的 1.59.3。
 *
 * 【为什么没有删掉】
 * 这些值属于服务端校验的一部分，删除后可能出现「所有接口返回参数错误」，
 * 而本项目没有可用的测试账号做回归，属于未验证的高风险改动。
 *
 * 【它们不是安全措施】
 * 伪装只影响服务端如何识别客户端，不会降低本应用对用户数据的保护强度。
 * 如果哪天服务端放开校验，可以在 [HeaderInterceptor] 里把这三项改为真实设备信息。
 * ────────────────────────────────────────────────────────────────────
 */
object ApiConfig {
    const val BASE_URL = "https://userapi.qiekj.com/"

    /** 协议版本号：服务端会校验，过低可能被拒 */
    const val VERSION = "1.59.3"

    /** 登录接口使用的渠道标识 */
    const val LOGIN_CHANNEL = "android_app"

    /** 业务接口使用的渠道标识（与登录接口不同，混用会被拒） */
    const val API_CHANNEL = "channel"

    const val PHONE_BRAND = "Redmi"
    const val USER_AGENT = "okhttp/3.14.9"
    const val CONTENT_TYPE = "application/x-www-form-urlencoded;charset=UTF-8"

    /** 饮水设备分类码 */
    const val CATEGORY_WATER = "5"

    /**
     * 位置风控校验使用的分类码。
     *
     * 【已知局限】`orderRisk/isCheckLocation` 在官方客户端里会带上经纬度，
     * 本项目只传 categoryCode + imei。它大概率只是「是否需要校验位置」的开关
     * （返回需要校验时官方才会弹定位授权），因此不带坐标通常不会导致接水失败；
     * 但这一推断未经真机验证。若出现「解锁失败且提示位置相关」，请优先怀疑这里。
     */
    const val CATEGORY_RISK = "04"
}
