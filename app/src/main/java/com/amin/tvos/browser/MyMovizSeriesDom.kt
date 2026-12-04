package com.amin.tvos.browser

/** MyMoviz's current title page and its normal season/watch controls. */
internal object MyMovizSeriesDom {
    val script = """
        function myMovizClassicTitle() {
          if (location.protocol !== 'https:' || location.hostname !== 'mymoviz.co' || location.port) return '';
          var match = location.pathname.match(/^\/tvshows\/(\d+)\/[a-z0-9][a-z0-9-]*\/?$/i);
          return match ? match[1] : '';
        }
        function myMovizPositive(value) {
          var number = toEnglishDigits(String(value || '').trim());
          return /^[1-9]\d{0,3}$/.test(number) ? number : '';
        }
        function myMovizClassicAccessPage() {
          if (!myMovizClassicTitle()) return false;
          var heading = document.querySelector('main#main section.nf h1#nfH.nf-t');
          var details = document.querySelector('main#main section.nf p.nf-n');
          return !!heading && !!details && clean(details.textContent) === '404' &&
            /^Error 404,?\s*Page not found$/i.test(clean(heading.textContent)) &&
            !document.querySelector('#downloads #episodes a.t-st[data-season], .mv-tv__season[data-season]');
        }
        function myMovizClassicWatch(doc, row, season, episode) {
          var title = myMovizClassicTitle();
          if (!title) return null;
          var controls = Array.from(row.querySelectorAll('a.t-watch'));
          controls = controls.concat(Array.from(doc.querySelectorAll('#tHead .t-act-tv a.t-watch')));
          return controls.find(function(anchor) {
            if (anchor.hasAttribute('download') || anchor.hasAttribute('data-trailer') ||
                anchor.hasAttribute('disabled') || anchor.getAttribute('aria-disabled') === 'true') return false;
            try {
              // Read only controls specifically marked Watch, then require the exact ordinary page.
              var url = new URL(anchor.getAttribute('href') || '', location.href);
              return url.origin === location.origin && !url.username && !url.password &&
                !url.search && !url.hash &&
                url.pathname.replace(/\/$/, '') === '/watch/' + title + '/' + season + '/' + episode;
            } catch (_) { return false; }
          }) || null;
        }
        function myMovizClassicRows(doc, season) {
          var rows = new Map();
          Array.from(doc.querySelectorAll('#downloads #sp .t-eps .t-ep[data-s][data-e]'))
            .forEach(function(row) {
              var episode = myMovizPositive(row.getAttribute('data-e'));
              if (myMovizPositive(row.getAttribute('data-s')) === season && episode && !rows.has(episode)) {
                rows.set(episode, row);
              }
            });
          return rows;
        }
        function myMovizClassicSeasonLink(tab, season) {
          try {
            var url = new URL(tab.getAttribute('href') || '', location.href);
            if (url.origin !== location.origin || url.username || url.password ||
                url.pathname !== location.pathname || url.search !== '?s=' + season ||
                (url.hash && url.hash !== '#episodes')) return null;
            url.hash = '';
            return url;
          } catch (_) { return null; }
        }
        async function myMovizClassicSeasonDoc(url, signal) {
          if (!url) return null;
          var response = await fetch(url.href, {
            credentials: 'same-origin', redirect: 'error', signal: signal
          });
          if (!response.ok) return null;
          var html = await response.text();
          return html.length <= 3_000_000 ? new DOMParser().parseFromString(html, 'text/html') : null;
        }
        async function myMovizClassicEditions() {
          if (!myMovizClassicTitle()) return null;
          var tabs = [];
          var seen = new Set();
          Array.from(document.querySelectorAll('#downloads #episodes a.t-st[data-season]'))
            .forEach(function(tab) {
              var season = myMovizPositive(tab.getAttribute('data-season'));
              if (season && !seen.has(season)) {
                seen.add(season);
                tabs.push({ id: season, name: clean((tab.querySelector('.t-stn') || tab).textContent),
                            url: myMovizClassicSeasonLink(tab, season) });
              }
            });
          if (!tabs.length) return null;

          var results = new Array(tabs.length);
          var next = 0;
          var deadline = Date.now() + 8_000;
          var requests = new AbortController();
          var cancel = setTimeout(function() { requests.abort(); }, 8_000);
          function collect(doc, season) {
            return Array.from(myMovizClassicRows(doc, season)).map(function(pair) {
              var episode = pair[0];
              return { id: season + '-ep-' + episode,
                       title: clean((pair[1].querySelector('.t-epn') || {}).textContent) || 'قسمت ' + episode,
                       actionPayload: '#mymoviz-s' + season + '-epnum-' + episode,
                       isAvailableOnline: !!myMovizClassicWatch(doc, pair[1], season, episode) };
            }).sort(function(a, b) { return Number(a.id.split('-').pop()) - Number(b.id.split('-').pop()); });
          }
          try {
            tabs.forEach(function(tab, index) { results[index] = collect(document, tab.id); });
            async function worker() {
              while (next < tabs.length && Date.now() < deadline) {
                var index = next++;
                var tab = tabs[index];
                if (results[index].length || !tab.url) continue;
                try {
                  // Follow the normal same-title season tab, with this WebView's existing session.
                  var page = await myMovizClassicSeasonDoc(tab.url, requests.signal);
                  if (page) results[index] = collect(page, tab.id);
                } catch (_) { /* a partial list still leaves the normal title page available */ }
              }
            }
            await Promise.all([worker(), worker()]);
          } finally {
            clearTimeout(cancel);
          }
          var seasons = tabs.map(function(tab, index) {
            return { id: tab.id, name: tab.name || 'فصل ' + tab.id, episodes: results[index] || [] };
          }).filter(function(season) { return !!season.episodes.length; });
          if (!seasons.length) return null;
          return [{ id: 'mymoviz-current', label: 'MyMoviz', isDefault: true, seasons: seasons }];
        }
        async function myMovizClassicActivate(season, episode, finish) {
          var row = myMovizClassicRows(document, season).get(episode);
          if (row) {
            var liveControl = myMovizClassicWatch(document, row, season, episode);
            if (liveControl && visible(liveControl)) {
              liveControl.click();
              return finish('CLICKED:mymoviz');
            }
            return finish('NOT_FOUND:play-control');
          }
          var tab = Array.from(document.querySelectorAll('#downloads #episodes a.t-st[data-season]'))
            .find(function(candidate) { return myMovizPositive(candidate.getAttribute('data-season')) === season; });
          var url = tab && myMovizClassicSeasonLink(tab, season);
          if (!url) return finish('NOT_FOUND:season');
          var current = location.href;
          var requests = new AbortController();
          var cancel = setTimeout(function() { requests.abort(); }, 5_000);
          try {
            var page = await myMovizClassicSeasonDoc(url, requests.signal);
            if (location.href !== current) return finish('REJECTED:page-changed');
            row = page && myMovizClassicRows(page, season).get(episode);
            var control = row && myMovizClassicWatch(page, row, season, episode);
            if (!control) return finish('NOT_FOUND:play-control');
            // The same-origin tab exposed an official Watch page for this exact episode.
            // A detached anchor cannot navigate by click, so follow its ordinary page.
            location.assign(new URL(control.getAttribute('href'), location.href).href);
            return finish('CLICKED:mymoviz');
          } catch (_) {
            return finish('NOT_FOUND:season-panel');
          } finally {
            clearTimeout(cancel);
          }
        }
    """.trimIndent()
}
