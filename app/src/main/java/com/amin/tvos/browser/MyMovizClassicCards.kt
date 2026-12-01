package com.amin.tvos.browser

/** Public feed/search rows observed on the current MyMoviz site. */
internal object MyMovizClassicCards {
    val script = """
        function parseClassicMyMoviz(doc, kind) {
          var seen = new Set();
          return Array.from(doc.querySelectorAll('li[data-feed-row]')).map(function(row) {
            var link = row.querySelector('h2.r-t a.r-a[href]');
            if (!link) return null;
            var url;
            try { url = new URL(link.getAttribute('href'), location.origin); }
            catch (e) { return null; }
            var route = url.pathname.match(/^\/(movies|tvshows)\/(\d+)\/[^/]+\/?$/);
            if (!route || url.origin !== location.origin) return null;
            var type = route[1] === 'movies' ? 'MOVIE' : 'SERIES';
            var key = route[1] + '/' + route[2];
            var title = nodeText(link, '.en-t').trim() || nodeText(link, '.r-fa').trim();
            if (!title || seen.has(key) || (kind && kind !== type)) return null;
            seen.add(key);
            var image = row.querySelector('.r-pos img');
            var poster = image && (image.getAttribute('data-src') || image.getAttribute('src'));
            var year = nodeText(link, '.en-y').match(/\d{4}/);
            var imdb = row.querySelector('a[href*="imdb.com/title/tt"]');
            var id = imdb && imdb.getAttribute('href').match(/tt\d{5,12}/i);
            var labels = nodeText(row, '.r-l3');
            var quality = labels.match(/(?:2160|1080|720|480)p/i);
            var episode = labels.match(/فصل\s*[0-9۰-۹٠-٩]+\s*قسمت\s*[0-9۰-۹٠-٩]+/);
            return {title:title.slice(0,140),kind:type,contentUrl:url.origin+url.pathname,
              posterUrl:poster && /^https:\/\//i.test(poster) ? poster : '',
              year:year ? year[0] : '', imdbId:id ? id[0].toLowerCase() : '',
              episodeLabel:episode ? episode[0] : '',
              genres:nodeText(row,'.r-gn').split('،').map(function(x){return x.trim();}).filter(Boolean).slice(0,4),
              hasPersianDub:/دوبله/.test(labels),hasPersianSubtitle:/زیرنویس\s*فارسی/.test(labels),
              maxQualityHeight:quality ? parseInt(quality[0],10) : 0,
              qualityLabel:quality ? quality[0] : ''};
          }).filter(Boolean).slice(0,24);
        }
    """.trimIndent()
}
