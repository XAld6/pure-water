package com.water.pure.data

/**
 * 接水时提交给服务端的优惠组合。
 *
 * 【为什么做成可选项】
 * 早期版本把优惠组合写死，其中 `promotionType = 8` 是「积分抵扣」，
 * 等于每次接水都强制用积分抵扣，用户既看不到也关不掉。
 * 现在由 [build] 按用户开关生成：关闭积分抵扣后不再携带该条目。
 *
 * 保留的两条占位优惠（-6 / -7）是官方客户端固定携带的字段，
 * 删掉可能导致服务端拒绝解锁，因此原样保留。
 */
object Promotions {

    /** 优惠类型：小票 */
    const val PROMO_TICKET = 4

    /** 优惠类型：积分 */
    const val PROMO_INTEGRAL = 8

    private const val BASE_ITEM =
        """{"assetId":"0","oldPromotionId":"","orgId":"0","promotionId":"0","promotionType":"%s"}"""

    private const val POINTS_ITEM =
        """{"assetId":"0","oldPromotionId":"0","orgId":"0","promotionId":"0","promotionType":"$PROMO_INTEGRAL"}"""

    /**
     * @param usePoints 是否使用积分抵扣
     */
    fun build(usePoints: Boolean): String {
        val items = listOf(BASE_ITEM.format("-6"), BASE_ITEM.format("-7")) +
            if (usePoints) listOf(POINTS_ITEM) else emptyList()
        return items.joinToString(prefix = "[", postfix = "]", separator = ",")
    }
}
