//go:build !windows

package main

import (
	"image"
	"image/color"
)

// Windows dışında (yalnızca geliştirme ve test için) düz renkli örnek görüntü.
func capture() (image.Image, error) {
	img := image.NewRGBA(image.Rect(0, 0, 320, 200))
	for i := range img.Pix {
		img.Pix[i] = 0xC0
	}
	img.Set(10, 10, color.RGBA{0, 255, 0, 255})
	return img, nil
}
