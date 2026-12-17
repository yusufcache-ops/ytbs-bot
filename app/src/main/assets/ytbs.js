// YTBS sayfasına eklenen yardımcılar (PC botundaki Selenium adımlarının karşılığı).
// Her fonksiyon JSON metni döndürür; uygulama evaluateJavascript ile çağırır.
window.YB = (function () {
  var ZAMAN = /^\d{1,2}:\d{2}$/;
  function gorunur(e) { return !!(e && (e.offsetWidth || e.offsetHeight || e.getClientRects().length)); }
  // İçinde başka satır olmayan, en az 10 metin kutulu satır = veri giriş satırı
  function satir() {
    var trs = document.querySelectorAll('tr');
    for (var i = 0; i < trs.length; i++) {
      var tr = trs[i];
      if (tr.querySelector('tr')) continue;
      var k = tr.querySelectorAll('input[type=text]');
      if (k.length >= 10) return tr;
    }
    return null;
  }
  function kutular() { var s = satir(); return s ? Array.prototype.slice.call(s.querySelectorAll('input[type=text]'), 0, 10) : []; }
  function seciliZaman(s) {
    var l = s.querySelectorAll('.ui-selectonemenu-label');
    for (var i = 0; i < l.length; i++) { var t = (l[i].textContent || '').trim(); if (ZAMAN.test(t)) return t.length == 4 ? '0' + t : t; }
    var sel = s.querySelectorAll('select');
    for (var j = 0; j < sel.length; j++) {
      var o = sel[j].selectedIndex >= 0 ? sel[j].options[sel[j].selectedIndex].text.trim() : '';
      if (ZAMAN.test(o)) return o.length == 4 ? '0' + o : o;
    }
    return null;
  }
  function ajaxBos() {
    var j = window.jQuery ? jQuery.active : 0;
    var p = (window.PrimeFaces && PrimeFaces.ajax && PrimeFaces.ajax.Queue && PrimeFaces.ajax.Queue.isEmpty) ? PrimeFaces.ajax.Queue.isEmpty() : true;
    return j === 0 && p;
  }
  return {
    // Hafif sorgu: yalnızca bekleyen istek var mı (sık sorulur)
    ajax: function () {
      var j = window.jQuery ? jQuery.active : 0;
      var p = (window.PrimeFaces && PrimeFaces.ajax && PrimeFaces.ajax.Queue && PrimeFaces.ajax.Queue.isEmpty) ? PrimeFaces.ajax.Queue.isEmpty() : true;
      return JSON.stringify({ bos: j === 0 && p, istek: j, kuyruk: !p });
    },
    durum: function () {
      var s = satir(), k = kutular();
      return JSON.stringify({
        satir: !!s && k.length >= 10, secili: s ? seciliZaman(s) : null,
        dolu: k.length ? (k[0].value || '').trim() !== '' : false,
        ajaxBos: ajaxBos(), hazir: document.readyState, url: location.href, eski: !!window.YB_ESKI,
        kutular: k.map(function (e) { return { deger: e.value || '', kilitli: !!(e.readOnly || e.disabled) }; })
      });
    },
    // Kutuyu odaklar ve içeriğini seçer; ardından uygulama gerçek tuş basışı gönderir
    odakla: function (i) {
      var e = kutular()[i]; if (!e) return JSON.stringify({ ok: false });
      // Bot yazarken ekran klavyesi açılmasın: tarayıcı inputmode="none" olan kutuda klavye göstermez (tuşlar yine işler)
      e.setAttribute('inputmode', 'none'); e.setAttribute('data-yb-sessiz', '1');
      e.scrollIntoView({ block: 'center' }); e.focus(); e.select && e.select();
      return JSON.stringify({ ok: document.activeElement === e });
    },
    // Giriş bitti: kutular eski haline döner, elle dokununca klavye yine açılır
    serbest: function () {
      var k = document.querySelectorAll('input[data-yb-sessiz]');
      for (var i = 0; i < k.length; i++) { k[i].removeAttribute('inputmode'); k[i].removeAttribute('data-yb-sessiz'); }
      return '{}';
    },
    deger: function (i) { var e = kutular()[i]; return JSON.stringify({ deger: e ? (e.value || '') : null }); },
    // Yedek yol: tuş basışı işlemezse değeri doğrudan yaz ve olayları tetikle
    zorlaYaz: function (i, v) {
      var e = kutular()[i]; if (!e) return JSON.stringify({ ok: false });
      e.setAttribute('inputmode', 'none'); e.setAttribute('data-yb-sessiz', '1');
      e.focus(); e.value = v;
      ['input', 'keyup', 'change'].forEach(function (t) { e.dispatchEvent(new Event(t, { bubbles: true })); });
      e.blur();
      return JSON.stringify({ ok: true, deger: e.value });
    },
    birak: function () { if (document.activeElement) document.activeElement.blur(); return '{}'; },
    // Satırdaki "+" (kaydet) düğmesi
    kaydet: function () {
      var s = satir(); if (!s) return JSON.stringify({ ok: false, neden: 'satır yok' });
      var b = s.querySelector('button, a.ui-button'); if (!b) return JSON.stringify({ ok: false, neden: 'düğme yok' });
      b.click(); return JSON.stringify({ ok: true });
    },
    // Kayıt sonrası tabloda dilimin satırını bulur, 10 değeri döndürür
    kayit: function (dilim) {
      var trs = document.querySelectorAll('tr');
      for (var i = 0; i < trs.length; i++) {
        var tr = trs[i]; if (tr.querySelector('input[type=text]')) continue;
        var td = tr.querySelectorAll(':scope > td'); if (td.length < 11) continue;
        var h = Array.prototype.map.call(td, function (x) { return (x.textContent || '').trim(); });
        for (var k = 0; k < h.length; k++) {
          var z = h[k]; if (ZAMAN.test(z) && (z.length == 4 ? '0' + z : z) === dilim && h.length > k + 10)
            return JSON.stringify({ bulundu: true, degerler: h.slice(k + 1, k + 11) });
        }
      }
      return JSON.stringify({ bulundu: false });
    },
    // Açık hata penceresi / mesaj var mı (teşhis)
    mesajlar: function () {
      var d = Array.prototype.slice.call(document.querySelectorAll('.ui-dialog, .ui-messages, .ui-growl-message'))
        .filter(gorunur).map(function (e) { return (e.innerText || '').trim().slice(0, 120); }).filter(function (t) { return t; });
      return JSON.stringify({ mesajlar: d });
    }
  };
})();
// Elle bir kutuya dokununca tarayıcı o kutuya yakınlaştırmasın: dokunuş anında yakınlaştırma o anki seviyede
// kısa süre kilitlenir (klavye açılırken), sonra serbest bırakılır; iki parmakla yakınlaştırma yine çalışır.
(function () {
  if (window.YB_ZOOM) return; window.YB_ZOOM = 1;
  var KILIT_MS = 1500;
  var meta = null, eski = null, bizim = false, genislik = 0, sayac = null, kilitli = false;
  function kutu(e) { return e && e.tagName === 'INPUT' && !e.hasAttribute('data-yb-sessiz'); } // bot yazarken dokunma
  function kilitle(ev) {
    if (!kutu(ev.target) || !window.visualViewport) return;
    var s = window.visualViewport.scale;
    if (!(s > 0)) return;
    if (!meta) {
      genislik = document.documentElement.clientWidth;
      if (!(genislik > 0)) return;
      meta = document.querySelector('meta[name=viewport]');
      if (meta) { eski = meta.getAttribute('content'); bizim = false; }
      else { meta = document.createElement('meta'); meta.name = 'viewport'; document.head.appendChild(meta); bizim = true; }
    }
    meta.setAttribute('content', 'width=' + genislik + ', minimum-scale=' + s + ', maximum-scale=' + s);
    kilitli = true;
    clearTimeout(sayac); sayac = setTimeout(birak, KILIT_MS);
  }
  // Etiketi silmek tarayıcıda kilidi kaldırmayabiliyor: serbest sınırlarla yeniden yazılır
  function birak() {
    clearTimeout(sayac);
    if (!meta || !kilitli) return;
    kilitli = false;
    meta.setAttribute('content', bizim ? 'width=' + genislik + ', minimum-scale=0.25, maximum-scale=5, user-scalable=yes' : (eski || ''));
  }
  document.addEventListener('pointerdown', kilitle, true); // zaten seçili kutuya yeniden dokunuş için
  document.addEventListener('focusin', kilitle, true);
  document.addEventListener('focusout', birak, true);
})();
'ok';
