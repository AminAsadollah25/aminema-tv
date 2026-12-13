package com.amin.tvos.data

import com.amin.tvos.data.model.CatalogKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FilmRoozPersonTest {
    private val service = "https://sean.robert-redford.net/"

    // Shaped like the site's own person archive (one director card, one actor card per page).
    private val page = """
        <title>دانلود روز - فیلم های Travis Knight - صفحه 2</title>
        <img src="/img/762-1142/cast/101716-Travis-Knight-687.jpg.webp">
        <div class="row m-0 mb-2 rounded p-2 border-bottom bg-white position-relative postMeta">
          <a href="/post/film/5729853/wildwood/" class="col-3 p-0 text-center"><img data-src="/img/354-532/cc001f30.jpg.webp"></a>
          <h3 class="mt-2 mb-2 pl-md-120 ltr"><a href="/post/film/5729853/wildwood/" class="text-dark">Wildwood (2026) <i class='fa fa-closed-captioning'></i></a></h3>
          <div class="col-12 py-1 px-0"><span class='badge badge-gray'>دوبله</span>  جنگل وحشی</div>
          <div class="col-12 p-1"><i class="fa fa-hourglass-half" style='width:14.4px'></i> ۱۳۰ دقیقه</div>
          <div class="col-12 d-md-block p-1"><i class='fa fa-star'></i> ۸.۵ از ۱۰ با ۴۱ هزار رای</div>
          <div class='col-12 mt-2 p-2 text-center ltr bg-light'><b>Travis Knight</b> <span style='font-size:11px'>/</span> <span class='rtl'>کارگردان و تهیه کننده</span></div>
        </div>
        <div class="row m-0 mb-2 rounded p-2 border-bottom bg-white position-relative postMeta">
          <a href="/post/series/5666860/pete-the-cat/"><img data-src="/img/354-532/4421cbd4.jpg.webp"></a>
          <h3 class="mt-2 mb-2 pl-md-120 ltr"><a href="/post/series/5666860/pete-the-cat/" class="text-dark">Pete the Cat (2017)</a></h3>
          <div class="col-12 p-1"><span class='badge badge-gray'> ناموجود</span></div>
          <div class='col-12 mt-2 p-2 text-center ltr bg-light'><b>Travis Knight</b> as Pete (41 episodes, 2017–2022)</div>
        </div>
        <a class='page-link' href='/archive/person/101716/travis-knight/'>1</a>
        <a class='page-link' href='/archive/person/101716/travis-knight/3/'>3</a>
        <a class='page-link' href='/archive/person/999/someone-else/9/'>9</a>
    """.trimIndent()

    @Test fun parsesCardsRolesAndPager() {
        val parsed = FilmRoozPerson.parse(page, "${service}archive/person/101716/travis-knight/2/", service)
        assertEquals("Travis Knight", parsed.name)
        assertEquals("${service}img/762-1142/cast/101716-Travis-Knight-687.jpg.webp", parsed.portraitUrl)
        assertEquals(3, parsed.lastPage)
        val (film, series) = parsed.credits
        assertEquals("Wildwood", film.item.title)
        assertEquals("2026", film.item.year)
        assertEquals("8.5", film.item.rating)
        assertEquals(CatalogKind.MOVIE, film.item.kind)
        assertEquals("${service}post/film/5729853/wildwood/", film.item.contentUrl)
        assertEquals("${service}img/354-532/cc001f30.jpg.webp", film.item.posterUrl)
        assertTrue(film.item.hasPersianDub && film.directed && !film.acted && film.available)
        assertEquals("کارگردان و تهیه کننده", film.role)
        assertEquals(CatalogKind.SERIES, series.item.kind)
        assertTrue(series.acted && !series.directed && !series.available && !series.item.hasPersianDub)
        assertEquals("Pete (41 episodes, 2017–2022)", series.role)
    }

    @Test fun acceptsOnlyTheProvidersOwnProfilePages() {
        assertEquals("${service}archive/person/53070/jacob-tremblay/",
            FilmRoozPerson.profileUrl("${service}archive/person/53070/jacob-tremblay/3/", service))
        assertNull(FilmRoozPerson.profileUrl("https://evil.example/archive/person/1/x/", service))
        assertNull(FilmRoozPerson.profileUrl("http://sean.robert-redford.net/archive/person/1/x/", service))
        assertNull(FilmRoozPerson.profileUrl("${service}archive/person/1/x/?a=b", service))
        assertNull(FilmRoozPerson.profileUrl("${service}post/film/1/x/", service))
        assertEquals("${service}archive/person/1/x/4/",
            FilmRoozPerson.pageUrl("${service}archive/person/1/x/", 4))
    }

    @Test fun ignoresForeignLinksInsideCards() {
        val foreign = page.replace("/post/film/5729853/wildwood/", "https://evil.example/post/film/1/x/")
        val parsed = FilmRoozPerson.parse(foreign, "${service}archive/person/101716/travis-knight/", service)
        assertEquals(1, parsed.credits.size)
        assertFalse(parsed.credits.single().item.title == "Wildwood")
    }
}
