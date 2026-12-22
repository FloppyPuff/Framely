package com.framely.android.core

enum class RateTier(
    val rateId: Int,
    val hz: Int,
    val label: String,
    val shortLabel: String,
) {
    AUTO(0, 0, "智能自动", "自动"),
    HZ_60(2, 60, "60 Hz", "60Hz"),
    HZ_90(1, 90, "90 Hz", "90Hz"),
    HZ_120(3, 120, "120 Hz", "120Hz"),
    HZ_144(4, 144, "144 Hz", "144Hz");

    companion object {
        fun fromRateId(id: Int): RateTier = entries.firstOrNull { it.rateId == id } ?: AUTO
    }
}

enum class LockStrategy(
    val code: String,
    val priority: Int,
    val title: String,
    val shortTag: String,
    val suppressAdfr: Boolean,
) {
    STRONG_140(
        code = "strong_140",
        priority = 140,
        title = "允许静止降频",
        shortTag = "动态节能",
        suppressAdfr = false,
    ),
    ULTRA_150(
        code = "ultra_150",
        priority = 150,
        title = "防静止降频",
        shortTag = "全局稳帧",
        suppressAdfr = true,
    );

    companion object {
        /**
         * 默认启用防静止降频（150 + 140 + 70 三层无令牌持久锁）；
         * 旧版持久化值为 `strong_140` 时保留关闭 ADFR 抑制，历史 `friendly_70` 自动迁移到默认防静止降频。
         */
        fun fromCode(code: String?): LockStrategy =
            if (code == STRONG_140.code) STRONG_140 else ULTRA_150
    }
}

data class CuratedAppHint(
    val packageName: String,
    val oemNote: String,
    val suggestedTier: RateTier,
)

object FindX10Profile {
    const val SERVICE_NAME = "oplusscreenmode"
    const val INTERFACE_DESCRIPTOR = "com.oplus.screenmode.IOplusScreenMode"

    const val FALLBACK_TX_REQUEST_GAME = 12
    const val FALLBACK_TX_REQUEST_RATE_TOKEN = 13
    const val FALLBACK_TX_ENTER_PS_RATE_TOKEN = 16
    const val FALLBACK_TX_REQUEST_MEMC = 21
    const val FALLBACK_TX_REQUEST_NEAR_FLASH_TOKEN = 31

    val CURATED_HINTS: Map<String, CuratedAppHint> = listOf(
        CuratedAppHint("com.ss.android.ugc.aweme", "视频页默认 90Hz", RateTier.HZ_120),
        CuratedAppHint("com.ss.android.ugc.aweme.lite", "视频页默认 90Hz", RateTier.HZ_120),
        CuratedAppHint("com.smile.gifmaker", "默认限制 90Hz", RateTier.HZ_120),
        CuratedAppHint("com.kuaishou.nebula", "默认限制 90Hz", RateTier.HZ_120),
        CuratedAppHint("com.autonavi.minimap", "导航默认 60Hz", RateTier.HZ_120),
        CuratedAppHint("com.baidu.BaiduMap", "导航容易掉到 60Hz", RateTier.HZ_120),
        CuratedAppHint("tv.danmaku.bili", "视频页易掉到 60Hz", RateTier.HZ_120),
        CuratedAppHint("com.tencent.mm", "小窗与视频号仅 90Hz", RateTier.HZ_120),
        CuratedAppHint("com.xingin.xhs", "图文滑动容易掉帧", RateTier.HZ_120),
        CuratedAppHint("com.sina.weibo", "信息流容易掉帧", RateTier.HZ_120),
        CuratedAppHint("com.tencent.qqlive", "视频页易掉到 60Hz", RateTier.HZ_120),
        CuratedAppHint("com.qiyi.video", "视频页易掉到 60Hz", RateTier.HZ_120),
        CuratedAppHint("com.oplus.camera", "建议用自动避免取景卡顿", RateTier.AUTO),
        CuratedAppHint("com.tencent.tmgp.sgame", "支持高帧率，推荐 144Hz", RateTier.HZ_144),
        CuratedAppHint("com.tencent.tmgp.pubgmhd", "支持高帧率，推荐 144Hz", RateTier.HZ_144),
        CuratedAppHint("com.tencent.tmgp.dfm", "支持高帧率，推荐 144Hz", RateTier.HZ_144),
        CuratedAppHint("com.tencent.lolm", "支持高帧率，推荐 144Hz", RateTier.HZ_144),
        CuratedAppHint("com.tencent.tmgp.cf", "支持高帧率，推荐 144Hz", RateTier.HZ_144),
        CuratedAppHint("com.tencent.tmgp.cod", "支持高帧率，推荐 144Hz", RateTier.HZ_144),
        CuratedAppHint("com.tencent.jkchess", "建议锁定高帧更顺滑", RateTier.HZ_144),
        CuratedAppHint("com.miHoYo.Yuanshen", "画质负载高，建议 120Hz 更稳", RateTier.HZ_120),
        CuratedAppHint("com.miHoYo.hkrpg", "画质负载高，建议 120Hz 更稳", RateTier.HZ_120),
    ).associateBy { it.packageName }
}
