package com.amin.tvos.ui.metadata

import org.junit.Assert.assertEquals
import org.junit.Test

class PersianMetadataLabelsTest {

    @Test
    fun translatesCommonEnglishGenreWithoutChangingPersianOrUnknownLabels() {
        assertEquals("تاریخی", "History".toPersianMetadataLabel())
        assertEquals("علمی‌تخیلی", "SCI-FI".toPersianMetadataLabel())
        assertEquals("کمدی عاشقانه", "romantic comedy film".toPersianMetadataLabel())
        assertEquals("سریال درام", "drama television series".toPersianMetadataLabel())
        assertEquals("درام", "درام".toPersianMetadataLabel())
        assertEquals("Neo Noir", "Neo Noir".toPersianMetadataLabel())
    }

    @Test
    fun genreNamesAreTheSameForEverySite() {
        assertEquals(listOf("معمایی"), "رازآلود".toGenreNames())
        assertEquals("Mystery".toGenreNames(), "رازآلود".toGenreNames())
        assertEquals("Sci-Fi".toGenreNames(), "علمی-تخیلی".toGenreNames())
        assertEquals("علمی تخیلی".toGenreNames(), "علمی-تخیلی".toGenreNames())
        assertEquals("Thriller".toGenreNames(), "هیجان انگیز".toGenreNames())
        assertEquals("Biography".toGenreNames(), "بیوگرافی".toGenreNames())
        assertEquals(listOf("اکشن", "ماجراجویی"), "اکشن و ماجراجویی".toGenreNames())
        assertEquals(listOf("درام"), "درام".toGenreNames())
    }
}
