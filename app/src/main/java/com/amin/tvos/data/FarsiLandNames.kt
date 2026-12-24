package com.amin.tvos.data

import com.amin.tvos.data.model.CatalogItem
import com.amin.tvos.data.model.CatalogKind
import java.net.URI
import java.util.Locale

/**
 * FarsiLand's lists carry only transliterated names; the Persian one is on each series' own page
 * ("Original title"). Read once from all public series pages on 2026-12-24, with the year the page
 * gives (some give none). Series published later get their name from the catalogue's own bounded
 * lookup or [NewEpisodesRepository]. Movies are not in here.
 */
internal object FarsiLandNames {
    data class Entry(val title: String, val year: String)

    fun of(contentUrl: String): Entry? {
        if (!contentUrl.contains("farsiland.com/tvshows/", ignoreCase = true)) return null
        val path = runCatching { URI(contentUrl).rawPath }.getOrNull() ?: return null
        return entries[path.lowercase(Locale.ROOT).trimEnd('/').substringAfter("/tvshows/", "")]
    }

    /** The same object when there is nothing to add. */
    fun localize(item: CatalogItem): CatalogItem {
        if (item.serviceId != "farsiland" || item.kind != CatalogKind.SERIES) return item
        val known = of(item.contentUrl) ?: return item
        val year = item.year.ifBlank { known.year }
        return when {
            !isPersian(item.title) ->
                item.copy(title = known.title, sourceTitle = item.sourceTitle.ifBlank { item.title }, year = year)
            year != item.year -> item.copy(year = year)
            else -> item
        }
    }

    fun isPersian(value: String): Boolean = value.any { it in '\u0600'..'\u06ff' }

    private val entries: Map<String, Entry> by lazy(LazyThreadSafetyMode.PUBLICATION) {
        TABLE.lineSequence().mapNotNull { line ->
            val cells = line.split('|')
            if (cells.size == 3) cells[0] to Entry(cells[1], cells[2]) else null
        }.toMap()
    }

    /** slug|name|year */
    private const val TABLE = """%da%a9%d9%88%da%86%d9%87-%d9%85%d8%b1%d9%88%d8%a7%d8%b1%db%8c%d8%af|کوچه مروارید|2014
1001-nights|هزار و یک شب|2025
18203|تبریز در مه|
2000-faced-man|مرد دوهزار چهره|
21-rooz|بیست و یک روز|2026
2shot|2شات|2023
35-milimetri|سی و پنج میلیمتری|2024
a-green-journey|سفر سبز|
a-house-in-darkness|خانه‌ای در تاریکی|
aalijenab|عالیجناب|2025
aban-2025|آبان|2025
abutaleb|ابوطالب|2025
accomplice|شریک جرم|2023
actor|آکتور|2023
afra|افرا|2021
aftab-parast|آفتاب پرست|2022
aghaye-khandeh|آقای خنده|2024
aghazadeh-e|آقازاده|2020
ajale-moalagh|اجل معلق|2025
akhare-khat|آخر خط|2020
aknoon|اکنون|2024
amirkabir|امیر کبیر|
amirli|آمرلی|2024
amsterdam|آمستردام|2023
anha|آنها|2021
anjomane-ashbah|انجمن اشباح|2025
anten|آنتن|2022
arezoohaye-chapaki|آرزوهای چپکی|2025
art-of-persia|هنر پارس|
arteshe-serr-2023-a|ارتش سری|2023
asheghaneh|عاشقانه|2017
ashoob|آشوب|2017
aspirin|آسپرین|
asre-jadid|عصر جدید|2019
at-the-end-of-the-night|در انتهای شب|2024
atseh|عطسه|2015
avaye-jadoei|آوای جادویی|2023
avicenna|بوعلی سینا|
az-yad-rafteh-2025|از یاد رفته|2025
azaazil|ازازیل|2025
bachelors-degree-holders|لیسانسه‌ها|
bad-days-pass|روزهای بد به در|
bakhaneman|باخنمان|2020
bamdade-khomar|بامداد خمار|2025
band-bazi|بند بازی|2022
baradar|برادر|
bazandeh|بازنده|2024
bazgasht|بازگشت|
befarmaeed-jaam|بفرمایید جام|2026
belite-yek-tarafeh|بلیط یک‌‌ طرفه|2025
below-eight|زیر هشت|
beretta-dastane-yek-aslahe|برتا: داستان یک اسلحه|2025
bi-atefeh|بی عاطفه|2026
bigonah-serial-ab|بیگناه|2022
bist-o-yek|بیست و یک|2026
bitter-coffee|قهوه تلخ|
blue-nissan-2023|نیسان آبی|2021
blue-whale|نهنگ آبی|2019
bounced-cheque|چک برگشتی|
breath|نفس|
cankel|کنکل|2025
capital|پایتخت|
chandshanbeh-ba-sina|چندشنبه با سینا|
chehreh-sho|چهره شو|2026
chidemaneh|چیدمانه|2023
chimney|دودکش|
choob-khat|چوب خط|2021
close-friend|کلوز فرند|2025
concertino|کنسرتینو|2024
da-vincis|داوینچیز|2023
dadsetan|دادستان|2021
dadzan|دادزن|2023
dariush|داریوش|2024
dast-be-mohreh|دست به مهره|2023
delroba|دلربا|2026
derakoola-series|دراکولا|2021
die-hard|جان سخت|2024
dirin-dirin-2020|دیرین دیرین|2020
div-mah-pishooni-2023-series|دیو و ماه پیشونی|2023
div-va-mahpishooni-2|دیو و ماهپیشونی 2|2025
dont-be-embarassed|خجالت نکش|2025
dont-cry-istanbul|گریه نکن استانبول|2024
door-dastha|دور دست ها|
dore-amir|دور امیر|
dorehami|دورهمی|
elclasico|الکلاسیکو|2025
eshghe-abadi|عشق ابدی|
espat-lait|اسپات لایت|
eteraf-mikonam|اعتراف می کنم|2026
eternal-train|قطار ابدی|
exir|اکسیر|
eydi-hd|عیدی اچ دی|2024
farar-az-tars|فرار از ترس|
fathers-coffee|قهوه پدری|2024
fight-club|فایت کلاب|2026
first-choice|اولین انتخاب|
fiti-land|فی تی لند|2024
flat-tire|پنچری|
football-360|فوتبال 360|2022
forbidden|ممنوعه|2018
fresh-start|زندگی از نو|
frog-ghoorbaghe-1399|قورباغه|
frozen-heart|قلب یخی|
fun-abutaleb|فان ابوطالب|2026
gang|گنگ|2025
gangester|گنگستر|2026
ganje-mozafar|گنج مظفر|
gardan-zani|گردن زنی|2024
gashte-vizheh-series|گشت ویژه|
ghahveye-tork|قهوه ترک|2023
ghebleye-alam|قبله عالم|2021
ghorbat|غربت|2024
gisoo-series|گیسو|2021
gol-ya-pooch|گل یا پوچ|2024
golden-tooth|دندون طلا|
gole-sang|گل سنگ|2026
golshifteh-2018|گلشیفته|2018
gonahe-fereshteh-series-2024|گناه فرشته|2023
gosal|گسل|
haft-khan-esfandiar|هفت خان اسفندیار|2025
hambazi|همبازی|2021
hamgonah-series-n|هم گناه|2020
hamkalaam|هم‌کلام|2026
hamrafigh-show|همرفیق|2020
hamsayeha|همسایه ها|
hashtag-auntie-cockroach|هشتگ خاله سوسکه|
hashto-nim-daghigheh|هشت و نیم دقیقه|
hat-trick|هت تریک|
heavenly-parasol|چرخ و فلک|
herfei|حرفه ای|2021
heysiat|حیثیت گمشده|2023
hezartoo|هزارتو|2026
hotel|هتل|
hoveida|هویدا|2023
i-am-a-tenant|من یک مستاجرم|
in-the-strand-of-zaiandeh-rood|در مسیر زاینده رود|
in-the-winds-eye|در چشم باد|
iranian-rally|رالی ایرانی|
jadoogar-series|جادوگر|2022
jalaleddin|جلال الدین|
jazireh|جزیره|2021
jazromad|جزر و مد|2025
jeyran-serial-2022|جیران|2022
jimy-jaam|جیمی جام|2026
joker|جوکر|2021
joker-2|جوکر 2|2024
joker-time|جوکر تایم|2022
kalagh|کلاغ|2026
kamion|کامیون|2020
kargadan|کرگدن|2019
karnaval|کارناوال|2025
karnavaltar|کارناول تر|2025
khab-o-bidar|خواب و بیدار|
khab-zadeh-2020|خواب زده|2020
khaen-koshi|خائن کشی|2023
khandevaneh|خندوانه|
khane-be-doosh|خانه به دوش|
khatoon-2003|خاتون|
khatoon-2021|خاتون|2021
khoonsard|خونسرد|
khosoof|خسوف|2021
kimdi|کیمدی|2026
koori|کوری|2026
lady-mansion|بانوی عمارت|
lagori|هفت سنگ|
lalaei|لالایی|2024
legionnaire|لژیونر|
lovers-secret|سر دلبران|
made-in-iran-1-2-3|ساخت ایران|2017
mafia-don|مافیا دُن|2025
mafia-nights-shabhaye-mafia|شب های مافیا|2020
mage-tamoome-omr-chandta-bahareh|مگه تموم عمر چند تا بهاره|2023
mah-lala|ماه لالا|2026
mahkoum|محکوم|2025
maho-palang|ماه و پلنگ|
malakeye-gedayan-99|ملکه گدایان|
man-too-man|من تو من|2026
mankan-2019|مانکن|2019
manshoor|منشور|2026
marde-hezar-chehreh|مرد هزار چهره|
marde-se-hezar-chehre|مرد سه هزار چهره|2026
mardome-mamooli-2021|مردم معمولی|2021
matador|ماتادور|
medical-centre|ساختمان پزشکان|
mehmooni-1401|مهمونی|2022
men-of-anjolos|مردان آنجلس|
mentalist|منتالیست|2023
meydane-sorkh|میدان سرخ|2021
meymoone-mast|میمون مست|2026
michael|میکائیل|
mikhaham-zendeh-bemanam|می خواهم زنده بمانم|2021
minoo|مینو|
moaviye|معاویه|2025
modesty|شرم|2020
mokaab|مکعب|2026
moo-be-moo|مو به مو|2025
moochin|موچین|2020
mordab|مرداب|
motarjem-2023|مترجم|2023
motherhood|مادرانه|
much-is-lost-at-high|دست بالای دست|
my-cousin|همزاد من|2024
my-sky|آسمان من|
my-uncle-napoleon|دایی جان ناپلئون|1976
my-villa|ویلای من|
naato|ناتو|2023
nargil|نارگیل|2021
new-camp-series-new|نیوکمپ|2023
nime-shab|نیمه شب|
nimrokh|نیم‌رخ|2026
nobate-leili|نوبت لیلی|2022
noon-khe|نون خ|2019
norouze-rangi-series|نوروز رنگی|2021
nurses|پرستاران|
o-positive|او مثبت|
occasion|اکازیون|2024
on-the-side-lines|در حاشیه|
on-time|بزنگاه|
once-upon-a-time|روزی روزگاری|
oscar|اسکار|2024
ostokhan-sooz|استخوان سوز|2026
padari|پادری|
pahlavi-hat|کلاه پهلوی|
passion-for-flying|شوق پرواز|
paytakht-6-series|پایتخت شش|2020
paytakht-7|پایتخت هفت|2025
pedar|پدر|2018
pedar-goardiula|پدر گواردیولا|2023
pedarkhandeh|پدرخوانده|2022
pedarsalar|پدر سالار|
pejman|پژمان|
persias-got-talent|پرشیاز گات تلنت|
persona|پرسونا|2025
pesare-dolfini|پسر دلفینی|2024
pikolo|پیکولو|2023
pishgoo|پیشگو|2021
pooste-shir|پوست شیر|2022
prophet-joseph|یوسف پیامبر|2008
pump|پامپ|
raghs-rooye-shisheh|رقص روی شیشه|2019
rahayam-kon-irani-serial-2023|رهایم کن|2023
raze-bagha|راز بقا|2022
reign-of-love|ولایت عشق|
rekaveri|ریکاوری|2019
relatively-bad-guys|بچه‌های نسبتا بد|
reward-of-darkness|ارمغان تاریکی|
ringo|رینگو|2025
robate-salibi|رباط صلیبی|2025
rooze-balva|روز بلوا|2021
roozhaye-bigharari|روزهای بی قراری|
roozi-roozegari-merikh-serial1|روزی روزگاری مریخ|2022
roshan|روشن|2026
saddam|صددام|2026
safe-house|خانه امن|2020
sahebdelan|صاحب دلان|
samandon|سمندون|
sarbedaran|سربداران|
sargijeh|سرگیجه|2023
sargijeh-2|سرگیجه|2024
sarzadeh|سرزده|2020
sarzamine-gomshodeh|سرزمین گمشده|2025
sarzamine-madari|سرزمین مادری|2023
sarzamine-shad|سرزمین شاد|2023
savushun|سووشون|2025
sayehbaz|سایه باز|2023
scorpion-in-love|عقرب عاشق|2023
sedato|صداتو|2023
sedaye-bartar|صدای برتر|2023
serial-daftare-yaddasht|دفتر یادداشت|2023
serial-del-2019|دل|2019
setayesh|ستایش|2010
seven-2023|هفت|2023
shab-ahangi|شب آهنگی|
shabakeye-makhfie-zanan|شبکه مخفی زنان|2022
shabe-jomeh|شب جمعه|
shabhaye-mafia-3|شب های مافیا 3|2021
shabhaye-mafia-4|شب های مافیا 4|2022
shabhaye-mafia-zodiac|شب های مافیا زودیاک|2023
shah-gol|شاه گل|2026
shahgoosh|شاهگوش|2013
shahrake-kelileh-va-demneh|شهرک کلیله و دمنه|2022
shahre-hert|شهر هرت|2024
shahriar|شهریار|
shahrzad|شهرزاد|2015
shame-irani|شام ایرانی|2024
shame-irani-2020|شام ایرانی|
shefrooni|شفرونی|2025
sheikh-bahaei|شیخ بهایی|
shekargah|شکارگاه|2025
shenasnameh|شناسنامه|2023
shish-maheh|شیش ماهه|2025
shoghal|شغال|2025
shookhi-kardam|شوخی کردم|
siah-chaleh|سیاه چاله|2023
siavash-series-1399|سیاورش|2021
simorgh|سیمرغ|
soda|سودا|2022
soghoot-iranian-series|سقوط|2023
soldier|سرباز|2020
sorkho-siah|سرخ و سیاه|2026
spin-off|اسپین آف|2026
stand-in|علی البدل|
sweet-and-sour|ترش و شیرین|
swords-edge|زیر تیغ|
tanhaeie-leila|تنهایی لیلا|
tasian|تاسیان|2025
taxi|تاکسی|2026
tehran-2020|تهران|2020
the-asphalt-jungle|جنگل آسفالت|2024
the-engineer-child|بچه مهندس|2018
the-english-bag|کیف انگلیسی|
the-enigma-of-the-shah|معمای شاه|2016
the-exemplaries|معراجی‌ها|
the-fall-of-sahara|پاییز صحرا|
the-fool|ابله|
the-forbidden-fruit|میوه ی ممنوعه|
the-girls-of-the-alley-of-sorrow|دختران کوچه غم|2025
the-green-house|خانه سبز|
the-legend-of-the-king-and-the-shepherd|سلطان شبان|
the-life-of-dr-gharib|روزگار قریب|
the-mokhtar-narrative|مختار نامه|2010
the-monster|هیولا|2019
the-north-pole|قطب شمال|2024
the-passengers|مسافران|
the-pillows|بالشها|
the-smell-of-blood-2020|بوی خون|2020
the-sore|جراحت|
the-sore-2|جراحت|
the-sweet-world-of-darya|دنیای شیرین دریا|
the-tenth-night|شب دهم|
the-wall|دیوار|
the-years-of-constitution|سال‌های مشروطه|
tnt|تی ان تی|2023
top-secret|فوق سری|
tv-channels-online|شبکه های تلویزیونی|
vafa|وفا|
vaghte-khab|وقت خواب|2023
vaghte-mobareze|وقت مبارزه|2026
vahshi|وحشی|2025
vasvaseh|وسوسه|
viper-of-tehran|افعی تهران|2024
wives|همسران|
yaghi-series|یاغی|2022
yal|یل|2026
yazdah|یازده|2021
years-of-being-away|سال های دور از خانه|2019
zaferani|زعفرانی|
zakhme-kari-se2|زخم کاری|2021
zamine-garm|زمین گرم|2020
zane-rooz|زن روز|2025
zarrafeh|زرافه|2026
zed|ضد|2023
zero-21|صفر 21|2020
zero-degree-turn|مدار صفر درجه|2007
zir-khaki|زیر خاکی|2020
zirzamin|زیرزمین|2023"""
}
