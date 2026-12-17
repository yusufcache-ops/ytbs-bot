//go:build windows

package main

import (
	"image"
	"syscall"

	"github.com/kbinani/screenshot"
)

// Ekran ölçeklendirmesi (%125, %150) açıkken de görüntü gerçek çözünürlükte alınsın; yoksa yazılar bulanık gelir.
func init() {
	_, _, _ = syscall.NewLazyDLL("user32.dll").NewProc("SetProcessDPIAware").Call()
}

// Birincil ekranın görüntüsü.
func capture() (image.Image, error) {
	return screenshot.CaptureDisplay(0)
}
