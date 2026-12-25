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
    // Giriş sayfası: kullanıcı adı ve şifre kutularını doldurur (doğrulama kodu ve Giriş düğmesi kullanıcıya kalır).
    // Kullanıcı adı kutusu: şifre kutusundan önceki, görünen son yazı kutusu.
    girisDoldur: function (kullanici, sifre) {
      var sf = document.querySelector('input[type=password]');
      if (!sf) return JSON.stringify({ ok: false, neden: 'şifre kutusu bulunamadı' });
      var hepsi = Array.prototype.slice.call(document.querySelectorAll('input'));
      var ad = null;
      for (var j = hepsi.indexOf(sf) - 1; j >= 0; j--) {
        var e = hepsi[j], t = (e.getAttribute('type') || 'text').toLowerCase();
        if ((t === 'text' || t === 'email' || t === 'tel') && e.offsetParent !== null && !e.readOnly && !e.disabled) { ad = e; break; }
      }
      if (!ad) return JSON.stringify({ ok: false, neden: 'kullanıcı adı kutusu bulunamadı' });
      var yaz = function (e, v) {
        var d = Object.getOwnPropertyDescriptor(window.HTMLInputElement.prototype, 'value');
        if (d && d.set) d.set.call(e, v); else e.value = v;
        ['input', 'change'].forEach(function (n) { e.dispatchEvent(new Event(n, { bubbles: true })); });
      };
      yaz(ad, kullanici); yaz(sf, sifre);
      return JSON.stringify({ ok: ad.value === kullanici && sf.value === sifre });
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
    // Giriş satırındaki saat listesinden dilimi seçer (eksik dilimi sonradan girmek için).
    // PrimeFaces listesi: etikete tıklanınca açılan paneldeki öğeye tıklanır; olmazsa gizli <select> değiştirilir.
    zamanSec: function (dilim) {
      var s = satir(); if (!s) return JSON.stringify({ ok: false, neden: 'satır yok' });
      if (seciliZaman(s) === dilim) return JSON.stringify({ ok: true });
      var es = function (t) { t = (t || '').trim(); return t.length == 4 ? '0' + t : t; };
      var lab = s.querySelector('.ui-selectonemenu-label');
      if (lab) {
        var kutu = lab.closest('.ui-selectonemenu'), id = kutu && kutu.id;
        lab.click();
        var panel = id ? document.getElementById(id + '_panel') : null;
        var li = Array.prototype.slice.call((panel || document).querySelectorAll('.ui-selectonemenu-item, li'))
          .filter(function (x) { return es(x.getAttribute('data-label') || x.textContent) === dilim; })[0];
        if (li) { li.click(); return JSON.stringify({ ok: true, yol: 'liste' }); }
        lab.click();
      }
      var sel = s.querySelectorAll('select');
      for (var j = 0; j < sel.length; j++) {
        for (var k = 0; k < sel[j].options.length; k++) {
          if (es(sel[j].options[k].text) === dilim) {
            sel[j].selectedIndex = k; sel[j].dispatchEvent(new Event('change', { bubbles: true }));
            return JSON.stringify({ ok: true, yol: 'select' });
          }
        }
      }
      return JSON.stringify({ ok: false, neden: dilim + ' listede yok' });
    },
    // Tablodaki saat başı kayıtları ve sayfadaki tarih (değer kağıdını tamamlamak için)
    tablo: function () {
      var tarih = null, ins = document.querySelectorAll('input');
      for (var j = 0; j < ins.length; j++) { var v = (ins[j].value || '').trim(); if (/^\d{2}\.\d{2}\.\d{4}$/.test(v)) { tarih = v; break; } }
      var out = [], tumu = [], trs = document.querySelectorAll('tr');
      for (var i = 0; i < trs.length; i++) {
        var tr = trs[i]; if (tr.querySelector('input[type=text]')) continue;
        var td = tr.querySelectorAll(':scope > td'); if (td.length < 11) continue;
        var h = Array.prototype.map.call(td, function (x) { return (x.textContent || '').trim(); });
        for (var k = 0; k < h.length; k++) {
          var z = h[k]; if (!ZAMAN.test(z) || h.length <= k + 10) continue;
          z = z.length == 4 ? '0' + z : z;
          tumu.push(z);
          if (/:00$/.test(z)) out.push([z].concat(h.slice(k + 1, k + 11)));
          break;
        }
      }
      return JSON.stringify({ tarih: tarih, satirlar: out, tumu: tumu });
    },
    // Açık hata penceresi / mesaj var mı (teşhis)
    mesajlar: function () {
      var d = Array.prototype.slice.call(document.querySelectorAll('.ui-dialog, .ui-messages, .ui-growl-message'))
        .filter(gorunur).map(function (e) { return (e.innerText || '').trim().slice(0, 120); }).filter(function (t) { return t; });
      return JSON.stringify({ mesajlar: d });
    }
  };
})();
'ok';
