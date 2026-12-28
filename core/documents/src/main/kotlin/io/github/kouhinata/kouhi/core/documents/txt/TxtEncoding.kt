package io.github.kouhinata.kouhi.core.documents.txt

import io.github.kouhinata.kouhi.core.documents.provider.DocumentFailure
import io.github.kouhinata.kouhi.core.documents.provider.DocumentProblemException
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction

internal class DecodedText(val text: String, val damaged: Boolean, val charset: Charset = Charsets.UTF_8)

/** Decodes TXT bytes, detecting UTF-8 and common legacy Western, Japanese, Chinese and Korean encodings. */
internal object TxtEncoding {
    private const val FORMAT = "TXT"
    private const val UTF8 = "UTF-8"
    private const val UNRECOGNIZED = "unrecognized"
    private val LEGACY_CHARSETS = listOf("Shift_JIS", "GB18030", "Big5", "EUC-KR", "windows-1252")

    private class Utf8Stats(val validBytes: Int, val invalidBytes: Int, val nonAsciiSequences: Int)

    private class LegacyMatch(val text: String, val charset: Charset, val unique: Boolean)

    private class Resolved(val text: String, val charset: Charset, val damaged: Boolean)

    fun decode(bytes: ByteArray): String = decodeChecked(bytes).text

    /** Same decoding, also telling whether damaged bytes had to be replaced with U+FFFD. */
    fun decodeChecked(bytes: ByteArray, format: String = FORMAT): DecodedText {
        val decoded = resolve(bytes, format)
        return DecodedText(decoded.text, decoded.damaged, decoded.charset)
    }

    /** The charset [decodeChecked] picks for bytes without a declared encoding. */
    fun detectCharset(bytes: ByteArray, format: String = FORMAT): Charset = resolve(bytes, format).charset

    private fun resolve(bytes: ByteArray, format: String): Resolved {
        if (startsWith(bytes, 0x00, 0x00, 0xFE, 0xFF) || startsWith(bytes, 0xFF, 0xFE, 0x00, 0x00)) {
            throw DocumentProblemException(DocumentFailure.UnsupportedEncoding(format, "UTF-32"))
        }
        if (startsWith(bytes, 0xFF, 0xFE)) {
            return Resolved(decodeWith(bytes, 2, Charsets.UTF_16LE, "UTF-16LE", format), Charsets.UTF_16LE, false)
        }
        if (startsWith(bytes, 0xFE, 0xFF)) {
            return Resolved(decodeWith(bytes, 2, Charsets.UTF_16BE, "UTF-16BE", format), Charsets.UTF_16BE, false)
        }
        if (startsWith(bytes, 0xEF, 0xBB, 0xBF)) {
            return Resolved(decodeWith(bytes, 3, Charsets.UTF_8, "UTF-8", format), Charsets.UTF_8, false)
        }
        if (bytes.any { it == 0.toByte() }) throw DocumentProblemException(DocumentFailure.NotText(format))
        if (bytes.any { it.isBinaryControl() }) throw DocumentProblemException(DocumentFailure.NotText(format))
        try {
            return Resolved(decodeStrict(bytes, 0, Charsets.UTF_8), Charsets.UTF_8, false)
        } catch (_: CharacterCodingException) {
            // Not strict UTF-8: check whether it is almost valid or a supported legacy encoding.
        }
        val total = bytes.size.toLong()
        val stats = utf8Stats(bytes)
        val almostValidUtf8 = stats.nonAsciiSequences > 0 && (
            stats.invalidBytes <= 2 ||
                (stats.invalidBytes * 100 <= total * 5 && stats.validBytes * 100 >= total * 95)
            )
        if (almostValidUtf8) {
            return Resolved(decodeLenient(bytes, Charsets.UTF_8), Charsets.UTF_8, true)
        }
        val legacy = detectLegacy(bytes)
        if (legacy != null) {
            if (legacy.unique) return Resolved(legacy.text, legacy.charset, false)
            throw unrecognized(format)
        }
        val fallbackUtf8 = stats.invalidBytes in 1..4 && stats.invalidBytes * 10 <= total
        if (fallbackUtf8) {
            return Resolved(decodeLenient(bytes, Charsets.UTF_8), Charsets.UTF_8, true)
        }
        throw unrecognized(format)
    }

    private fun unrecognized(format: String): DocumentProblemException =
        DocumentProblemException(DocumentFailure.UnsupportedEncoding(format, UNRECOGNIZED))

    private fun detectLegacy(bytes: ByteArray): LegacyMatch? {
        var bestText: String? = null
        var bestCharset: Charset? = null
        var bestScore = Double.NEGATIVE_INFINITY
        var secondScore = Double.NEGATIVE_INFINITY
        var plausible = 0
        for (name in LEGACY_CHARSETS) {
            val charset = try {
                Charset.forName(name)
            } catch (_: Exception) {
                continue
            }
            val text = try {
                decodeStrict(bytes, 0, charset)
            } catch (_: CharacterCodingException) {
                continue
            }
            val score = when (name) {
                "Shift_JIS" -> shiftJisScore(text)
                "GB18030", "Big5" -> chineseScore(text)
                "EUC-KR" -> koreanScore(text)
                else -> westernScore(text)
            } ?: continue
            plausible++
            if (score > bestScore) {
                secondScore = bestScore
                bestScore = score
                bestText = text
                bestCharset = charset
            } else if (score > secondScore) {
                secondScore = score
            }
        }
        if (plausible == 0 || bestText == null || bestCharset == null) return null
        return LegacyMatch(bestText, bestCharset, plausible == 1 || bestScore - secondScore >= 0.15)
    }

    private fun shiftJisScore(text: String): Double? {
        var count = 0
        var kana = 0
        var jp = 0
        var cjk = 0
        var full = 0
        var ascii = 0
        var punct = 0
        var other = 0
        for (ch in text) {
            if (ch.isWhitespace()) continue
            if (isBadChar(ch)) return null
            count++
            val code = ch.code
            when {
                code in 0x3040..0x30FF -> kana++
                code in 0x4E00..0x9FFF -> {
                    if (JP_KANJI[code]) jp++ else cjk++
                }
                code in 0x3000..0x303F || code in 0xFF00..0xFFEF -> full++
                code < 128 && ch.isLetterOrDigit() -> ascii++
                isPunctuation(ch) -> punct++
                else -> other++
            }
        }
        if (count == 0) return null
        val score = (
            kana * 2.0 + jp * 1.5 + cjk * 0.15 + full * 0.2 +
                ascii * 0.3 + punct * 0.2 - other * 4.0
            ) / count
        return if (score >= 0.45) score else null
    }

    private fun chineseScore(text: String): Double? {
        var count = 0
        var cjk = 0
        var common = 0
        var full = 0
        var ascii = 0
        var punct = 0
        var other = 0
        for (ch in text) {
            if (ch.isWhitespace()) continue
            if (isBadChar(ch)) return null
            count++
            val code = ch.code
            when {
                code in 0x4E00..0x9FFF -> {
                    cjk++
                    if (COMMON_HAN[code]) common++
                }
                code in 0x3000..0x303F || code in 0xFF00..0xFFEF -> full++
                code < 128 && ch.isLetterOrDigit() -> ascii++
                isPunctuation(ch) -> punct++
                else -> other++
            }
        }
        if (count == 0) return null
        val score = (
            common * 1.0 + (cjk - common) * 0.1 + full * 0.25 +
                ascii * 0.3 + punct * 0.2 - other * 4.0
            ) / count
        return if (score >= 0.45) score else null
    }

    private fun koreanScore(text: String): Double? {
        var count = 0
        var hangul = 0
        var hangulHits = 0
        var cjk = 0
        var commonCjk = 0
        var full = 0
        var ascii = 0
        var punct = 0
        var other = 0
        for (ch in text) {
            if (ch.isWhitespace()) continue
            if (isBadChar(ch)) return null
            count++
            val code = ch.code
            when {
                code in 0xAC00..0xD7A3 -> {
                    hangul++
                    if (COMMON_HANGUL[code]) hangulHits++
                }
                code in 0x4E00..0x9FFF -> {
                    cjk++
                    if (COMMON_HAN[code]) commonCjk++
                }
                code in 0x3000..0x303F || code in 0xFF00..0xFFEF -> full++
                code < 128 && ch.isLetterOrDigit() -> ascii++
                isPunctuation(ch) -> punct++
                else -> other++
            }
        }
        if (count == 0 || hangul == 0) return null
        // Ordinary Korean prose is nearly all Hangul syllables; other legacy decodes of the
        // same bytes are a mix, so require Hangul to dominate the other letters and keep a
        // small common-syllable floor against accidental all-Hangul short Chinese pairs.
        if (hangul * 10 < (hangul + cjk + other) * 9) return null
        if (hangulHits * 5 < hangul) return null
        val score = (
            hangulHits * 1.2 + (hangul - hangulHits) * 0.7 + commonCjk * 0.2 +
                full * 0.2 + ascii * 0.25 + punct * 0.2 - other * 4.0
            ) / count
        return if (score >= 0.5) score else null
    }

    private fun westernScore(text: String): Double? {
        var count = 0
        var allowed = 0
        for (ch in text) {
            if (ch.isWhitespace()) continue
            if (isBadChar(ch)) return null
            count++
            if (WESTERN_ALLOWED[ch.code]) allowed++
        }
        if (count == 0) return null
        val score = allowed.toDouble() / count
        return if (score >= 0.9) score else null
    }

    private fun utf8Stats(bytes: ByteArray): Utf8Stats {
        var valid = 0
        var invalid = 0
        var sequences = 0
        var index = 0
        while (index < bytes.size) {
            val first = bytes[index].toInt() and 0xFF
            when {
                first < 0x80 -> {
                    valid++
                    index++
                }
                first in 0xC2..0xDF -> {
                    if (isContinuation(bytes, index + 1)) {
                        valid += 2
                        sequences++
                        index += 2
                    } else {
                        invalid++
                        index++
                    }
                }
                first in 0xE0..0xEF -> {
                    if (isContinuation(bytes, index + 1) && isContinuation(bytes, index + 2) &&
                        validSecondByte(first, bytes[index + 1])
                    ) {
                        valid += 3
                        sequences++
                        index += 3
                    } else {
                        invalid++
                        index++
                    }
                }
                first in 0xF0..0xF4 -> {
                    if (isContinuation(bytes, index + 1) && isContinuation(bytes, index + 2) &&
                        isContinuation(bytes, index + 3) && validSecondByte(first, bytes[index + 1])
                    ) {
                        valid += 4
                        sequences++
                        index += 4
                    } else {
                        invalid++
                        index++
                    }
                }
                else -> {
                    invalid++
                    index++
                }
            }
        }
        return Utf8Stats(valid, invalid, sequences)
    }

    private fun isContinuation(bytes: ByteArray, index: Int): Boolean {
        if (index >= bytes.size) return false
        val value = bytes[index].toInt() and 0xFF
        return value in 0x80..0xBF
    }

    private fun validSecondByte(first: Int, secondByte: Byte): Boolean {
        val second = secondByte.toInt() and 0xFF
        return when (first) {
            0xE0 -> second >= 0xA0
            0xED -> second <= 0x9F
            0xF0 -> second >= 0x90
            0xF4 -> second <= 0x8F
            else -> true
        }
    }

    private fun isBadChar(ch: Char): Boolean {
        if (ch == '\t' || ch == '\n' || ch == '\r') return false
        val type = Character.getType(ch)
        return type == Character.UNASSIGNED.toInt() ||
            type == Character.PRIVATE_USE.toInt() ||
            type == Character.SURROGATE.toInt() ||
            type == Character.CONTROL.toInt()
    }

    private fun isPunctuation(ch: Char): Boolean = when (Character.getType(ch)) {
        Character.DASH_PUNCTUATION.toInt(),
        Character.START_PUNCTUATION.toInt(),
        Character.END_PUNCTUATION.toInt(),
        Character.CONNECTOR_PUNCTUATION.toInt(),
        Character.OTHER_PUNCTUATION.toInt(),
        Character.INITIAL_QUOTE_PUNCTUATION.toInt(),
        Character.FINAL_QUOTE_PUNCTUATION.toInt(),
        -> true
        else -> false
    }

    private fun Byte.isBinaryControl(): Boolean {
        val value = toInt() and 0xFF
        return value < 0x20 && value != 0x09 && value != 0x0A && value != 0x0D &&
            value != 0x0B && value != 0x0C
    }

    private fun decodeWith(bytes: ByteArray, offset: Int, charset: Charset, label: String, format: String): String = try {
        decodeStrict(bytes, offset, charset)
    } catch (error: CharacterCodingException) {
        throw DocumentProblemException(DocumentFailure.Damaged(format, "invalid $label text"), error)
    }

    private fun decodeStrict(bytes: ByteArray, offset: Int, charset: Charset): String {
        val decoder = charset.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
        return decoder.decode(ByteBuffer.wrap(bytes, offset, bytes.size - offset)).toString()
    }

    private fun decodeLenient(bytes: ByteArray, charset: Charset): String {
        val decoder = charset.newDecoder()
            .onMalformedInput(CodingErrorAction.REPLACE)
            .onUnmappableCharacter(CodingErrorAction.REPLACE)
        return decoder.decode(ByteBuffer.wrap(bytes)).toString()
    }

    private fun startsWith(bytes: ByteArray, vararg prefix: Int): Boolean {
        if (bytes.size < prefix.size) return false
        for (index in prefix.indices) {
            if ((bytes[index].toInt() and 0xFF) != prefix[index]) return false
        }
        return true
    }

    private fun booleanTable(chars: String): BooleanArray {
        val table = BooleanArray(0x10000)
        for (ch in chars) table[ch.code] = true
        return table
    }

    private val COMMON_HAN: BooleanArray by lazy {
        val table = booleanTable(SIMPLIFIED_HANZI)
        for (ch in TRADITIONAL_HANZI) table[ch.code] = true
        table
    }
    private val JP_KANJI: BooleanArray by lazy { booleanTable(JAPANESE_KANJI) }
    private val COMMON_HANGUL: BooleanArray by lazy { booleanTable(KOREAN_SYLLABLES) }
    private val WESTERN_ALLOWED: BooleanArray by lazy {
        val table = BooleanArray(0x10000)
        for (code in 0x20..0x7E) table[code] = true
        for (ch in WESTERN_EXTRA) table[ch.code] = true
        table['\u00A0'.code] = true
        table
    }

    private const val SIMPLIFIED_HANZI =
        "的一是不了在人有我他这个们中来上大为和国地到以说时要就出会可也你对生能而子那得于着下自之年过发后作里用道行所然家种事成方多经么去法学如都同现当没动面起看定天分还进好小部其些主样理心她本前开但因只从想实日军者意无力它与长把机十民第公此已工使情明性知全三又关点正业外将两高间由问很最重并物手应战向头文体政美相见被利什二等产或新己制身果加西斯月话合回特代内信表化老给世位次度门任常先海通教儿原东声提立及比员解水名真论处走义各入几口认条平系气题活尔更别打女变四神总何电数安少报才结反受目太量再感建务做接必场件计管期市直德资命山金指克许统区保至队形社便空决治展马科司五基眼书非则听白却界达光放强即像难且权思王象完设式色路记南品住告类求据程北边死张该交规万取拉格望觉术领共确传师观清今切院让识候带导争运笑飞风步改收根干造言联持组每济车亲极林服快办议往元英士证近失转夫令准布始怎呢存未远叫台单影具罗字爱击流备兵连调深商算质团集百需价花党华城石级整府离况亚请技际约示复病息究线似官火断精满支视消越器容照须九增研写称企八功吗包片史委乎查轻易早曾除农找装广显吧阿李标谈吃图念六引历首医局突专费号尽另周较注语仅考落青随选列武红响虽推势参希古众构房半节土投某案黑维革划敌致陈律足态护七兴派孩验责营星够章音跟志底站严巴例防族供效续施留讲型料终答紧黄绝奇察母京段依批群项故按河米围江织害斗双境客纪采举杀攻父苏密低朝友诉止细愿千值仍男钱破网热助倒育属坐帝限船脸职速刻乐否刚威毛状率甚独球般普怕弹校苦创假久错承印晚兰试股拿脑预谁益阳若哪微尼继送急血惊伤素药适波夜省初喜卫源食险待述陆习置居劳财环排福纳欢雷警获模充负云停木游龙树疑层冷洲冲射略范竟句室异激汉村哈策演简卡罪判担州静退既衣您宗积余痛检差富灵协角占配征修皮挥胜降阶审沉坚善妈刘读啊超免压银买皇养伊怀执副乱抗犯追帮宣佛岁航优怪香田铁控税左右份穿艺背阵草脚概恶块顿敢守酒岛托央户烈洋哥索胡款靠评版宝座释景顾弟登货互付伯慢欧换闻危忙核暗姐介坏讨丽良序升监临亮露永呼味野架域沙掉括舰鱼杂误湾吉减编楚肯测败屋跑梦散温困剑渐封救贵枪缺楼县尚毫移娘朋画班智亦耳恩短掌恐遗固席松秘谢鲁遇康虑幸均销钟诗藏赶剧票损忽巨炮旧端探湖录叶春乡附吸予礼港雨呀板庭妇归睛饭额含顺输摇招婚脱补谓督毒油疗旅泽材灭逐莫笔亡鲜词圣择寻厂睡博勒烟授诺伦岸奥唐卖俄炸载洛健堂旁宫喝借君禁阴园谋宋避抓荣姑孙逃牙束跳顶玉镇雪午练迫爷篇肉嘴馆遍凡础洞卷坦牛宁纸诸训私庄祖丝翻暴森塔默握戏隐熟骨访弱蒙歌店鬼软典欲萨伙遭盘爸扩盖弄雄稳忘亿刺拥徒姆杨齐赛趣曲刀床迎冰虚玩析窗醒妻透购替塞努休虎扬途侵刑绿兄迅套贸毕唯谷轮库迹尤竞街促延震弃甲伟麻川申缓潜闪售灯针哲络抵朱埃抱鼓植纯夏忍页杰筑折郑贝尊吴秀混臣雅振染盛怒舞圆搞狂措姓残秋培迷诚宽宇猛摆梅毁伸摩盟末乃悲拍丁赵硬麦蒋操耶阻订彩抽赞魔纷沿喊违妹浪汇币丰蓝殊献桌啦瓦莱援译夺汽烧距裁偏符勇触课敬尾仪莲"
    private const val TRADITIONAL_HANZI =
        "的一是不了在人有我他這個們中來上大為和國地到以說時要就出會可也你對生能而子那得於著下自之年過發後作裡用道行所然家種事成方多經麼去法學如都同現當沒動面起看定天分還進好小部其些主樣理心她本前開但因只從想實日軍者意無力它與長把機十民第公此已工使情明性知全三又關點正業外將兩高間由問很最重並物手應戰向頭文體政美相見被利什二等產或新己制身果加西斯月話合回特代內信表化老給世位次度門任常先海通教兒原東聲提立及比員解水名真論處走義各入幾口認條平系氣題活爾更別打女變四神總何電數安少報才結反受目太量再感建務做接必場件計管期市直德資命山金指克許統區保至隊形社便空決治展馬科司五基眼書非則聽白卻界達光放強即像難且權思王象完設式色路記南品住告類求據程北邊死張該交規萬取拉格望覺術領共確傳師觀清今切院讓識候帶導爭運笑飛風步改收根幹造言聯持組每濟車親極林服快辦議往元英士證近失轉夫令準布始怎呢存未遠叫台單影具羅字愛擊流備兵連調深商算質團集百需價花黨華城石級整府離況亞請技際約示復病息究線似官火斷精滿支視消越器容照須九增研寫稱企八功嗎包片史委乎查輕易早曾除農找裝廣顯吧阿李標談吃圖念六引歷首醫局突專費號盡另周較注語僅考落青隨選列武紅響雖推勢參希古眾構房半節土投某案黑維革劃敵致陳律足態護七興派孩驗責營星夠章音跟志底站嚴巴例防族供效續施留講型料終答緊黃絕奇察母京段依批群項故按河米圍江織害鬥雙境客紀採舉殺攻父蘇密低朝友訴止細願千值仍男錢破網熱助倒育屬坐帝限船臉職速刻樂否剛威毛狀率甚獨球般普怕彈校苦創假久錯承印晚蘭試股拿腦預誰益陽若哪微尼繼送急血驚傷素藥適波夜省初喜衛源食險待述陸習置居勞財環排福納歡雷警獲模充負雲停木遊龍樹疑層冷洲衝射略範竟句室異激漢村哈策演簡卡罪判擔州靜退既衣您宗積餘痛檢差富靈協角占配征修皮揮勝降階審沉堅善媽劉讀啊超免壓銀買皇養伊懷執副亂抗犯追幫宣佛歲航優怪香田鐵控稅左右份穿藝背陣草腳概惡塊頓敢守酒島托央戶烈洋哥索胡款靠評版寶座釋景顧弟登貨互付伯慢歐換聞危忙核暗姐介壞討麗良序升監臨亮露永呼味野架域沙掉括艦魚雜誤灣吉減編楚肯測敗屋跑夢散溫困劍漸封救貴槍缺樓縣尚毫移娘朋畫班智亦耳恩短掌恐遺固席松秘謝魯遇康慮幸均銷鐘詩藏趕劇票損忽巨炮舊端探湖錄葉春鄉附吸予禮港雨呀板庭婦歸睛飯額含順輸搖招婚脫補謂督毒油療旅澤材滅逐莫筆亡鮮詞聖擇尋廠睡博勒煙授諾倫岸奧唐賣俄炸載洛健堂旁宮喝借君禁陰園謀宋避抓榮姑孫逃牙束跳頂玉鎮雪午練迫爺篇肉嘴館遍凡礎洞卷坦牛寧紙諸訓私莊祖絲翻暴森塔默握戲隱熟骨訪弱蒙歌店鬼軟典欲薩夥遭盤爸擴蓋弄雄穩忘億刺擁徒姆楊齊賽趣曲刀床迎冰虛玩析窗醒妻透購替塞努休虎揚途侵刑綠兄迅套貿畢唯谷輪庫跡尤競街促延震棄甲偉麻川申緩潛閃售燈針哲絡抵朱埃抱鼓植純夏忍頁傑築折鄭貝尊吳秀混臣雅振染盛怒舞圓搞狂措姓殘秋培迷誠寬宇猛擺梅毀伸摩盟末乃悲拍丁趙硬麥蔣操耶阻訂彩抽贊魔紛沿喊違妹浪匯幣豐藍殊獻桌啦瓦萊援譯奪汽燒距裁偏符勇觸課敬尾儀蓮"
    private const val JAPANESE_KANJI =
        "一二三四五六七八九十百千万円日月火水木金土曜年時分秒間今前後午上下中外内右左東西南北大小高安新古長短多少早速遅明暗白黒赤青色人男子父母兄弟姉妹友先生学校教室会社員国語数理社本科山川田口目耳手足力気元天空海島花草犬猫魚鳥虫食飲見聞話読書行来帰入出立座歩走飛泳買売待持貸借開閉押引送届使作直治死生住知思考答問言伝名何誰吾輩猫無当薄所泣事記憶漢字私僕彼女氏様達者方等"
    private const val KOREAN_SYLLABLES =
        "이다는하고에서지를한가기도로은만있습니자대그라어아나수해야와요되면게본것들과보래계정말안못없않같란려또더전일있었는데하지지만하는으로부터까지에게께서보다처럼하고서도은는이가을를의에와과도모두그렇지만그리고그러나그래서따라서또는및위해대한통해관한위한있습니다합니다입니다했습니다년월일사람시간나라한국어텍스트세계오늘날씨좋네요"
    private const val WESTERN_EXTRA =
        "éèêëàâäçîïôöùûüñáíóúãõåæøœßÉÈÊËÀÂÄÇÎÏÔÖÙÛÜÑÁÍÓÚÃÕÅÆØŒŠšŽž«»¡¿€£¥—–‘’“”…°©®™±·"
}
