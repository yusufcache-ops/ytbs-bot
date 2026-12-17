package main

import (
	"bytes"
	"image/png"
	"net/http"
	"net/http/httptest"
	"os"
	"testing"
)

func TestAnahtarVeGoruntu(t *testing.T) {
	dir := t.TempDir()
	key = loadKey(dir)
	if len(key) != 6 {
		t.Fatalf("anahtar 6 hane olmali: %q", key)
	}
	if again := loadKey(dir); again != key {
		t.Fatalf("anahtar kalici degil: %q != %q", again, key)
	}
	if _, err := os.Stat(dir + "/ytbs-ekran-anahtar.txt"); err != nil {
		t.Fatal(err)
	}
	srv := httptest.NewServer(handler())
	defer srv.Close()

	// Anahtarsız ve yanlış anahtarla görüntü verilmez
	for _, q := range []string{"", "?k=000000x"} {
		r, _ := http.Get(srv.URL + "/ekran.png" + q)
		if r.StatusCode != http.StatusForbidden {
			t.Fatalf("anahtarsiz istek reddedilmeli, %d", r.StatusCode)
		}
	}
	r, err := http.Get(srv.URL + "/ekran.png?k=" + key)
	if err != nil || r.StatusCode != 200 {
		t.Fatalf("goruntu alinamadi: %v %v", err, r.StatusCode)
	}
	var buf bytes.Buffer
	_, _ = buf.ReadFrom(r.Body)
	img, err := png.Decode(&buf)
	if err != nil || img.Bounds().Dx() == 0 {
		t.Fatalf("gecerli PNG degil: %v", err)
	}
	d, _ := http.Get(srv.URL + "/durum?k=" + key)
	if d.StatusCode != 200 {
		t.Fatalf("durum: %d", d.StatusCode)
	}

	// 10 yanlış denemeden sonra doğru anahtar da reddedilir (deneme yanılma engeli)
	for i := 0; i < 10; i++ {
		_, _ = http.Get(srv.URL + "/durum?k=yanlis")
	}
	if b, _ := http.Get(srv.URL + "/durum?k=" + key); b.StatusCode != http.StatusForbidden {
		t.Fatalf("cok yanlis denemeden sonra reddedilmeli, %d", b.StatusCode)
	}
}
