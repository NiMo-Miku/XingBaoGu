package com.xingbaogu.core.database.backup

/**
 * 导入时把外部账单的分类名归到账本里已有的分类，依次尝试：
 * 1. 原分类是兜底的「其他」（微信账单没有分类列）时，按备注里的交易类型/商品关键词猜内置分类；
 * 2. 同义词表：支付宝等常见分类名 → 内置分类名；
 * 3. 与已有一级或二级分类名模糊相似（编辑距离相似度 ≥ 0.6）；
 * 4. 都不命中则保留原名，由写入阶段自动新建同名分类。
 * 同义词与关键词只在账本里已有对应分类时生效，不会凭空造出分类层级。
 */
internal object ImportCategoryMatcher {
    /** 外部常见一级分类 → 内置一级分类。 */
    private val synonyms: Map<String, String> = mapOf(
        "餐饮美食" to "食品餐饮", "食品饮料" to "食品餐饮", "饮食" to "食品餐饮", "吃吃喝喝" to "食品餐饮",
        "交通出行" to "出行交通", "出行" to "出行交通", "车辆费用" to "出行交通",
        "服饰装扮" to "购物消费", "服饰内衣" to "购物消费", "日用百货" to "购物消费", "购物" to "购物消费",
        "数码电器" to "购物消费", "美妆美容" to "购物消费",
        "文化休闲" to "休闲娱乐", "运动户外" to "休闲娱乐", "娱乐" to "休闲娱乐",
        "医疗健康" to "健康医疗", "医疗" to "健康医疗",
        "教育培训" to "文化教育", "教育" to "文化教育",
        "生活服务" to "居家生活", "充值缴费" to "居家生活", "通讯物流" to "居家生活",
        "住房车辆" to "居家生活", "住房车位" to "居家生活", "居家" to "居家生活",
        "亲友代付" to "送礼人情", "人情往来" to "送礼人情", "社交" to "送礼人情",
        "商业服务" to "其他", "公共事业" to "其他",
    )

    /** 备注里出现这些关键词时归到对应的一级分类，靠前的优先。 */
    private val keywords: List<Pair<String, Regex>> = listOf(
        "出行交通" to Regex("滴滴|打车|地铁|公交|高铁|火车|航班|航空|加油|停车|共享单车|骑车|代驾|客运|出租车"),
        "居家生活" to Regex("话费|流量|宽带|电费|水费|燃气|物业|房租|供暖|水电"),
        "健康医疗" to Regex("医院|药房|药店|诊所|体检|口腔|牙科|挂号|疫苗"),
        "文化教育" to Regex("学费|培训|课程|考试|网课|学校|幼儿园|书城|书店|打印"),
        "休闲娱乐" to Regex("电影|游戏|steam|会员|视频|音乐|演出|旅游|门票|景区|酒店|民宿|健身|彩票|直播"),
        "送礼人情" to Regex("红包|礼物|礼金|鲜花|蛋糕|份子|转账"),
        "食品餐饮" to Regex("餐饮|食堂|餐厅|美食|外卖|美团|饿了么|肯德基|麦当劳|奶茶|咖啡|超市|便利店|烘焙|卤|粉面|火锅|小吃|水果|轻食| pizza|汉堡"),
        "购物消费" to Regex("淘宝|天猫|京东|拼多多|商城|旗舰店|服饰|数码|电器|唯品会|得物|订单"),
    )

    private const val FALLBACK = "其他"
    private const val PARENT_THRESHOLD = 0.6
    private const val CHILD_THRESHOLD = 0.75

    /** 账本里已有的可见分类：一级名 → 其二级名列表。 */
    data class Catalog(val parentsByName: Map<String, List<String>>) {
        companion object { val EMPTY = Catalog(emptyMap()) }
    }

    data class Resolved(val parent: String, val child: String?)

    fun resolve(rawParent: String, rawChild: String?, remark: String?, catalog: Catalog): Resolved {
        val existing = catalog.parentsByName
        val name = rawParent.trim()
        val parentWasKnown = name in existing
        var parent = name.ifEmpty { FALLBACK }
        // 1. 兜底的「其他」用备注关键词猜一个更具体的分类。
        if (parent == FALLBACK) guessFromRemark(remark.orEmpty(), existing.keys)?.let { parent = it }
        // 2. 同义词。
        if (parent !in existing) synonyms[parent]?.takeIf { it in existing }?.let { parent = it }
        // 3. 与一级名、再与二级名模糊匹配；二级命中时归到它所属的一级。
        if (parent !in existing) {
            val fuzzyParent = fuzzy(parent, existing.keys, PARENT_THRESHOLD)
                ?: existing.entries.firstNotNullOfOrNull { (p, kids) -> fuzzy(parent, kids, CHILD_THRESHOLD)?.let { p } }
            fuzzyParent?.let { parent = it }
        }
        // 子类：原父类本来就在账本里时照旧保留（没有就新建）；父类被改挂时只保留能对上的子类。
        val rawChildName = rawChild?.trim().orEmpty()
        val child = when {
            rawChildName.isEmpty() || rawChildName == parent -> null
            // 父类将被新建时子类随之新建；父类被改挂到已有分类时只保留能对上的子类。
            parentWasKnown || parent !in existing -> rawChildName
            else -> fuzzy(rawChildName, existing[parent].orEmpty(), PARENT_THRESHOLD)
        }
        return Resolved(parent, child)
    }

    private fun guessFromRemark(remark: String, known: Set<String>): String? =
        keywords.firstOrNull { (_, pattern) -> pattern.containsMatchIn(remark) }?.first?.takeIf { it in known }

    /** 相似度最高且不低于 [threshold] 的候选；全部低于阈值返回 null。 */
    private fun fuzzy(target: String, candidates: Collection<String>, threshold: Double): String? {
        if (target.isEmpty()) return null
        var best: String? = null
        var bestScore = threshold
        for (candidate in candidates) {
            val score = similarity(target, candidate)
            if (score >= bestScore) { bestScore = score; best = candidate }
        }
        return best
    }

    fun similarity(a: String, b: String): Double {
        if (a.isEmpty() || b.isEmpty()) return 0.0
        val longest = maxOf(a.length, b.length)
        val score = 1.0 - levenshtein(a, b).toDouble() / longest
        // 一个名字包含另一个（如「打车出行」含「打车」）时视为足够接近，比字符编辑更能反映同类。
        val contains = minOf(a.length, b.length) >= 2 && (a in b || b in a)
        return if (contains) maxOf(score, 0.8) else score
    }

    private fun levenshtein(a: String, b: String): Int {
        var previous = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            var current = IntArray(b.length + 1)
            current[0] = i
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                current[j] = minOf(previous[j] + 1, current[j - 1] + 1, previous[j - 1] + cost)
            }
            previous = current
        }
        return previous[b.length]
    }
}
