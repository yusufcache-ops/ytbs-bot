// YTBS Ekran: SCADA laptopunun ekran görüntüsünü aynı ağdaki YTBS Bot uygulamasına verir.
// Kurulum gerektirmez; çalıştırılınca adresi ve anahtarı gösterir. Görüntü yalnızca anahtarı bilen cihaza verilir.
package main

import (
	"bytes"
	"crypto/rand"
	"crypto/subtle"
	"encoding/json"
	"fmt"
	"image"
	"image/png"
	"net"
	"net/http"
	"os"
	"path/filepath"
	"strings"
	"sync"
	"time"
)

const (
	httpPort = 8765
	findPort = 8766
	findAsk  = "YTBS-BUL"
	findSay  = "YTBS-EKRAN"
)

var (
	key      string
	lastMu   sync.Mutex
	wrong    = map[string][]time.Time{} // adres -> yanlış anahtar denemeleri
	lastFrom string
	lastAt   time.Time
	served   int
)

// Anahtar: 6 haneli sayı; programın yanındaki dosyada saklanır ki her açılışta değişmesin.
func loadKey(dir string) string {
	p := filepath.Join(dir, "ytbs-ekran-anahtar.txt")
	if b, err := os.ReadFile(p); err == nil {
		if k := strings.TrimSpace(string(b)); len(k) >= 6 {
			return k
		}
	}
	b := make([]byte, 6)
	if _, err := rand.Read(b); err != nil {
		panic(err)
	}
	k := ""
	for _, x := range b {
		k += string(rune('0' + int(x)%10))
	}
	_ = os.WriteFile(p, []byte(k+"\r\n"), 0600)
	return k
}

// Anahtar doğru mu? Aynı adresten 5 dakikada 10 yanlış denemeden sonra o adres 5 dakika reddedilir
// (6 haneli anahtarın deneme yanılmayla bulunmasına karşı).
func keyOK(r *http.Request) bool {
	from := remote(r)
	now := time.Now()
	lastMu.Lock()
	defer lastMu.Unlock()
	keep := wrong[from][:0]
	for _, t := range wrong[from] {
		if now.Sub(t) < 5*time.Minute {
			keep = append(keep, t)
		}
	}
	wrong[from] = keep
	if len(keep) >= 10 {
		return false
	}
	if subtle.ConstantTimeCompare([]byte(r.URL.Query().Get("k")), []byte(key)) == 1 {
		return true
	}
	wrong[from] = append(wrong[from], now)
	if len(wrong[from]) == 10 {
		fmt.Printf("  %s  %s adresinden 10 yanlis anahtar: 5 dakika reddedilecek\n", now.Format("15:04"), from)
	}
	return false
}

func remote(r *http.Request) string {
	host, _, err := net.SplitHostPort(r.RemoteAddr)
	if err != nil {
		return r.RemoteAddr
	}
	return host
}

func encode(img image.Image) ([]byte, error) {
	var buf bytes.Buffer
	enc := png.Encoder{CompressionLevel: png.BestSpeed}
	if err := enc.Encode(&buf, img); err != nil {
		return nil, err
	}
	return buf.Bytes(), nil
}

func handler() http.Handler {
	mux := http.NewServeMux()
	// Ekran görüntüsü (PNG). Her istekte yeniden alınır: bayat görüntü verilmez.
	mux.HandleFunc("/ekran.png", func(w http.ResponseWriter, r *http.Request) {
		if !keyOK(r) {
			http.Error(w, "anahtar yanlis", http.StatusForbidden)
			return
		}
		img, err := capture()
		if err != nil {
			http.Error(w, "ekran alinamadi: "+err.Error(), http.StatusInternalServerError)
			return
		}
		data, err := encode(img)
		if err != nil {
			http.Error(w, "goruntu hazirlanamadi: "+err.Error(), http.StatusInternalServerError)
			return
		}
		w.Header().Set("Content-Type", "image/png")
		w.Header().Set("Cache-Control", "no-store")
		w.Header().Set("X-Zaman", time.Now().Format("15:04:05"))
		_, _ = w.Write(data)
		lastMu.Lock()
		lastFrom, lastAt = remote(r), time.Now()
		served++
		lastMu.Unlock()
	})
	// Bağlantı denemesi: anahtar doğru mu, program çalışıyor mu.
	mux.HandleFunc("/durum", func(w http.ResponseWriter, r *http.Request) {
		if !keyOK(r) {
			http.Error(w, "anahtar yanlis", http.StatusForbidden)
			return
		}
		host, _ := os.Hostname()
		w.Header().Set("Content-Type", "application/json")
		_ = json.NewEncoder(w).Encode(map[string]any{"ad": host, "zaman": time.Now().Format("15:04:05"), "surum": 1})
	})
	return mux
}

// Aynı ağdaki uygulama "YTBS-BUL" diye sorar; adresimizi öğrenmesi için yanıt veririz (anahtar gönderilmez).
func discovery() {
	conn, err := net.ListenUDP("udp4", &net.UDPAddr{Port: findPort})
	if err != nil {
		fmt.Println("  Not: otomatik bulma acilamadi (", err, "); adresi uygulamaya elle yaz.")
		return
	}
	host, _ := os.Hostname()
	buf := make([]byte, 64)
	for {
		n, from, err := conn.ReadFromUDP(buf)
		if err != nil {
			continue
		}
		if strings.TrimSpace(string(buf[:n])) == findAsk {
			_, _ = conn.WriteToUDP([]byte(fmt.Sprintf("%s %d %s", findSay, httpPort, host)), from)
		}
	}
}

// Bu bilgisayarın ağ adresleri (192.168.x.x gibi).
func addresses() []string {
	var out []string
	ifs, _ := net.Interfaces()
	for _, i := range ifs {
		if i.Flags&net.FlagUp == 0 || i.Flags&net.FlagLoopback != 0 {
			continue
		}
		addrs, _ := i.Addrs()
		for _, a := range addrs {
			if ipn, ok := a.(*net.IPNet); ok {
				if ip := ipn.IP.To4(); ip != nil && !ip.IsLinkLocalUnicast() {
					out = append(out, ip.String())
				}
			}
		}
	}
	return out
}

func main() {
	exe, _ := os.Executable()
	key = loadKey(filepath.Dir(exe))

	fmt.Println()
	fmt.Println("  YTBS Ekran calisiyor. Bu pencere acik kaldigi surece tablet bu ekrani okuyabilir.")
	fmt.Println()
	addrs := addresses()
	if len(addrs) == 0 {
		fmt.Println("  Ag adresi bulunamadi: Wi-Fi bagli mi?")
	}
	for _, a := range addrs {
		fmt.Printf("  Adres   : %s\n", a)
	}
	fmt.Printf("  Anahtar : %s\n", key)
	fmt.Println()
	fmt.Println("  YTBS Bot > Ayarlar > Okuma kaynagi > Laptop programi: adresi ve anahtari gir (ya da Bul'a bas).")
	fmt.Println("  Windows guvenlik duvari sorarsa iki kutuyu da isaretleyip izin ver.")
	fmt.Println("  Laptop uykuya gecerse ya da ekran kilitlenirse okuma durur.")
	fmt.Println("  Kapatmak icin bu pencereyi kapat.")
	fmt.Println()

	if _, err := capture(); err != nil {
		fmt.Println("  UYARI: ekran goruntusu alinamiyor:", err)
	}

	go discovery()
	go func() { // durum satırı
		for range time.Tick(30 * time.Second) {
			lastMu.Lock()
			if served > 0 {
				fmt.Printf("  %s  son okuma %s (%s), toplam %d\n", time.Now().Format("15:04"), lastAt.Format("15:04:05"), lastFrom, served)
			}
			lastMu.Unlock()
		}
	}()

	srv := &http.Server{Addr: fmt.Sprintf(":%d", httpPort), Handler: handler(), ReadHeaderTimeout: 5 * time.Second}
	if err := srv.ListenAndServe(); err != nil {
		fmt.Println("  HATA: program baslatilamadi:", err)
		fmt.Println("  (Program zaten acik olabilir.) Kapatmak icin Enter'a bas.")
		_, _ = fmt.Scanln()
	}
}
