package icu.xinbio.xipo.music.data

import icu.xinbio.xipo.music.model.Track
import net.sourceforge.pinyin4j.PinyinHelper
import net.sourceforge.pinyin4j.format.HanyuPinyinCaseType
import net.sourceforge.pinyin4j.format.HanyuPinyinOutputFormat
import net.sourceforge.pinyin4j.format.HanyuPinyinToneType
import net.sourceforge.pinyin4j.format.HanyuPinyinVCharType

/**
 * High-speed native Chinese + Pinyin + Initials + Artist Alias search index for 4,500+ lossless tracks.
 * Supports multi-token queries (e.g. "周杰伦 晴天", "霉霉", "打雷姐", "盆栽", "zjl qt") with sub-5ms lookup.
 */
class SearchEngine {
    companion object {
        /**
         * Canonical lowercase artist key -> common Chinese/English/fan nicknames & aliases.
         * Every alias is also automatically indexed with full Pinyin & initials.
         */
        private val ARTIST_ALIASES: Map<String, List<String>> = mapOf(
            // Western pop / rock / hip-hop / EDM
            "taylor swift" to listOf("霉霉", "泰勒", "泰勒斯威夫特", "老霉"),
            "the weeknd" to listOf("盆栽", "盆栽哥", "盆栽精", "威肯"),
            "lana del rey" to listOf("打雷", "打雷姐", "拉娜德雷", "雷姐"),
            "justin bieber" to listOf("比伯", "丁日", "贾斯汀比伯", "jb"),
            "imagine dragons" to listOf("梦龙", "梦龙乐队"),
            "ed sheeran" to listOf("黄老板", "艾德希兰", "黄瓜"),
            "troye sivan" to listOf("戳爷", "特洛耶"),
            "charlie puth" to listOf("断眉", "查理普斯"),
            "billie eilish" to listOf("碧梨", "比莉", "比利"),
            "adele" to listOf("阿黛尔", "鸡腿", "呆鹅"),
            "rihanna" to listOf("蕾哈娜", "日日", "山东天后"),
            "eminem" to listOf("姆爷", "阿姆", "埃米纳姆"),
            "coldplay" to listOf("酷玩", "酷玩乐队"),
            "maroon 5" to listOf("魔力红", "骚当"),
            "adam levine" to listOf("骚当", "魔力红"),
            "the chainsmokers" to listOf("烟鬼", "烟鬼组合"),
            "shawn mendes" to listOf("萌德", "肖恩蒙德兹"),
            "avicii" to listOf("a神", "艾维奇", "电音之神"),
            "alan walker" to listOf("教主", "艾伦沃克", "电音教主"),
            "dua lipa" to listOf("啪姐", "杜阿利帕"),
            "camila cabello" to listOf("卡妹", "卡米拉"),
            "selena gomez" to listOf("傻脸娜", "赛琳娜", "脸脸"),
            "ariana grande" to listOf("a妹", "爱莉安娜"),
            "lady gaga" to listOf("嘎嘎", "老鳖"),
            "katy perry" to listOf("水果姐", "凯蒂佩里"),
            "bruno mars" to listOf("火星哥", "布鲁诺马尔斯"),
            "kanye west" to listOf("侃爷", "坎耶", "ye"),
            "drake" to listOf("公鸭", "德雷克"),
            "post malone" to listOf("马龙", "波斯特马龙", "破马龙"),
            "sza" to listOf("洗茶"),
            "doja cat" to listOf("豆荚猫"),
            "sabrina carpenter" to listOf("匠妹", "萨布丽娜"),
            "onerepublic" to listOf("共和时代", "一体共和"),
            "fall out boy" to listOf("打倒男孩", "fob"),
            "green day" to listOf("绿日", "绿日乐队"),
            "linkin park" to listOf("林肯公园", "lp"),
            "westlife" to listOf("西城男孩"),
            "backstreet boys" to listOf("后街男孩", "bsb"),
            "twenty one pilots" to listOf("二十一飞行员", "top"),
            "daft punk" to listOf("蠢朋克", "傻朋克"),
            "avril lavigne" to listOf("艾薇儿"),
            "sia" to listOf("洗牙", "希雅"),
            "ellie goulding" to listOf("绵羊姐", "艾丽高登"),
            "justin timberlake" to listOf("贾老板", "jt"),
            "harry styles" to listOf("哈卷"),
            "clean bandit" to listOf("清洁盗贼"),
            "martin garrix" to listOf("小马丁"),
            "calvin harris" to listOf("高富帅", "卡尔文哈里斯"),
            "david guetta" to listOf("大卫库塔"),
            "cardi b" to listOf("卡迪b", "卡姐"),
            "sasha alex sloan" to listOf("悲伤姐", "萨莎"),
            "alec benjamin" to listOf("本杰明"),
            "lauv" to listOf("六弟", "劳夫"),
            "mariah carey" to listOf("牛姐", "玛丽亚凯莉"),
            "celine dion" to listOf("席琳迪翁", "席琳"),
            "jessie j" to listOf("结石姐"),
            "kelly clarkson" to listOf("肥k", "凯莉克拉克森"),
            "alicia keys" to listOf("枪姐", "艾丽西亚凯斯"),
            "usher" to listOf("亚瑟小子"),
            "james blunt" to listOf("上尉诗人"),
            "the script" to listOf("手稿乐队"),
            "olivia rodrigo" to listOf("椰子", "奥利维亚"),
            "hoyo-mix" to listOf("米哈游", "原神", "星穹铁道", "崩坏"),
            "xxxtentacion" to listOf("x神", "小x"),
            "the kid laroi" to listOf("拉罗伊"),

            // K-pop & J-pop
            "blackpink" to listOf("粉墨", "墨", "bp", "블랙핑크"),
            "bigbang" to listOf("大棒", "爆炸", "bb", "빅뱅"),
            "g-dragon" to listOf("权志龙", "gd", "鸡涌", "龙哥"),
            "jennie" to listOf("珍妮", "妮妮", "金珍妮"),
            "i-dle" to listOf("女娃", "孩子们", "gidle", "(g)i-dle"),
            "chanyeol" to listOf("朴灿烈", "灿烈"),
            "iu" to listOf("李知恩", "知恩"),
            "bts" to listOf("防弹", "防弹少年团"),
            "exo" to listOf("茶蛋"),
            "twice" to listOf("兔瓦斯"),
            "米津玄师" to listOf("八爷", "kenshi yonezu"),
            "yoasobi" to listOf("夜游"),
            "宇多田光" to listOf("熊光"),
            "radwimps" to listOf("你的名字"),

            // Mandarin & Cantonese
            "周杰伦" to listOf("周董", "杰伦", "jay", "jay chou"),
            "陈奕迅" to listOf("eason", "e神", "吹神", "医生", "陈胖子"),
            "eason and the duo band" to listOf("陈奕迅", "eason", "e神"),
            "林俊杰" to listOf("jj", "老林", "行走的cd"),
            "薛之谦" to listOf("老薛", "谦谦", "joker"),
            "g.e.m.邓紫棋" to listOf("邓紫棋", "gem", "金鱼", "棋棋"),
            "邓紫棋" to listOf("gem", "g.e.m.", "金鱼"),
            "王菲" to listOf("菲姐", "天后", "faye"),
            "五月天" to listOf("阿信", "mayday"),
            "许嵩" to listOf("vae", "老许"),
            "汪苏泷" to listOf("小泷", "silence"),
            "毛不易" to listOf("毛毛", "巨星"),
            "周深" to listOf("深深", "卡布"),
            "陶喆" to listOf("dt", "david tao"),
            "方大同" to listOf("khalil"),
            "王力宏" to listOf("二哥", "力宏"),
            "孙燕姿" to listOf("姿妈", "燕姿"),
            "梁静茹" to listOf("鱼姐", "静茹"),
            "蔡依林" to listOf("jolin", "淋淋"),
            "田馥甄" to listOf("hebe", "老田"),
            "s.h.e" to listOf("she", "蛇团"),
            "张学友" to listOf("歌神", "学友"),
            "张国荣" to listOf("哥哥", "leslie"),
            "刘德华" to listOf("华仔", "andy"),
            "郭富城" to listOf("城城"),
            "谭咏麟" to listOf("校长", "谭校长"),
            "张敬轩" to listOf("轩仔", "轩公"),
            "容祖儿" to listOf("joey"),
            "杨千嬅" to listOf("大笑姑婆"),
            "林忆莲" to listOf("sandy"),
            "莫文蔚" to listOf("karen"),
            "张惠妹" to listOf("阿妹", "amei"),
            "蔡健雅" to listOf("tanya"),
            "a-lin" to listOf("黄丽玲", "alin", "天生歌姬"),
            "黄丽玲" to listOf("a-lin", "alin", "天生歌姬"),
            "苏打绿" to listOf("吴青峰", "鱼丁糸", "青峰"),
            "周传雄" to listOf("小刚"),
            "张靓颖" to listOf("海豚音"),
            "王心凌" to listOf("甜心教主"),
            "杨丞琳" to listOf("rainie"),
            "罗志祥" to listOf("小猪"),
            "潘玮柏" to listOf("潘帅"),
            "张杰" to listOf("杰哥"),
            "徐佳莹" to listOf("lala", "拉拉"),
            "戴佩妮" to listOf("penny"),
            "卢广仲" to listOf("小队长"),
            "beyond" to listOf("黄家驹", "家驹"),
            "陈小春" to listOf("山鸡哥"),
            "梅艳芳" to listOf("梅姐", "芳姐"),
            "林子祥" to listOf("阿lam"),
            "谢霆锋" to listOf("锋哥"),
            "李克勤" to listOf("零瑕疵"),
            "古巨基" to listOf("基仔"),
            "草东没有派对" to listOf("草东"),
            "万能青年旅店" to listOf("万青")
        )

        fun aliasesForArtist(artist: String): List<String> {
            val lower = artist.lowercase()
            if (lower.isBlank()) return emptyList()
            val out = LinkedHashSet<String>()
            for ((canonical, list) in ARTIST_ALIASES) {
                if (lower == canonical || lower.contains(canonical)) {
                    out.addAll(list)
                }
            }
            return out.toList()
        }
    }

    private data class IndexedTrack(
        val track: Track,
        val rawLower: String,
        val aliasLower: String,
        val fullPinyin: String,
        val initials: String,
        val titleLower: String,
        val artistLower: String
    )

    private val fmt = HanyuPinyinOutputFormat().apply {
        caseType = HanyuPinyinCaseType.LOWERCASE
        toneType = HanyuPinyinToneType.WITHOUT_TONE
        vCharType = HanyuPinyinVCharType.WITH_V
    }

    @Volatile
    private var entries: List<IndexedTrack> = emptyList()

    fun buildIndex(tracks: List<Track>) {
        entries = tracks.map { t ->
            val aliases = aliasesForArtist(t.artist)
            val aliasStr = if (aliases.isEmpty()) "" else aliases.joinToString(" ")
            val combined = if (aliasStr.isEmpty()) "${t.title} ${t.artist} ${t.album}" else "${t.title} ${t.artist} ${t.album} $aliasStr"
            val (fullPy, initPy) = toPinyinAndInitials(combined)
            IndexedTrack(
                track = t,
                rawLower = combined.lowercase(),
                aliasLower = aliasStr.lowercase(),
                fullPinyin = fullPy,
                initials = initPy,
                titleLower = t.title.lowercase(),
                artistLower = t.artist.lowercase()
            )
        }
    }

    fun search(query: String, limit: Int = 80): List<Track> {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return emptyList()
        val tokens = q.split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (tokens.isEmpty()) return emptyList()

        val scored = ArrayList<Pair<Int, Track>>(64)
        for (item in entries) {
            var score = 0
            var allMatch = true
            for (tok in tokens) {
                val s = when {
                    item.titleLower.startsWith(tok) -> 120
                    item.titleLower.contains(tok) -> 90
                    item.artistLower.contains(tok) -> 75
                    item.aliasLower.isNotEmpty() && item.aliasLower.contains(tok) -> 72
                    item.rawLower.contains(tok) -> 55
                    item.initials.contains(tok) -> 45
                    item.fullPinyin.contains(tok) -> 35
                    else -> 0
                }
                if (s == 0) {
                    allMatch = false
                    break
                }
                score += s
            }
            if (allMatch) {
                scored.add(score to item.track)
            }
        }
        scored.sortByDescending { it.first }
        return scored.take(limit).map { it.second }
    }

    private fun toPinyinAndInitials(text: String): Pair<String, String> {
        val full = StringBuilder(text.length * 3)
        val init = StringBuilder(text.length)
        for (ch in text) {
            if (ch.code in 0x4E00..0x9FFF) {
                val arr = runCatching { PinyinHelper.toHanyuPinyinStringArray(ch, fmt) }.getOrNull()
                val py = arr?.firstOrNull()
                if (!py.isNullOrEmpty()) {
                    full.append(py)
                    init.append(py[0])
                }
            } else if (ch.isLetterOrDigit()) {
                val lc = ch.lowercaseChar()
                full.append(lc)
                init.append(lc)
            }
        }
        return full.toString() to init.toString()
    }
}
