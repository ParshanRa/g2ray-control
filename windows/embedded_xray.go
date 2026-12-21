package main

import (
	"bytes"
	"compress/gzip"
	_ "embed"
	"fmt"
	"io"
	"os"
	"path/filepath"
)

//go:embed embedded/xray.exe.gz
var embeddedXrayGz []byte

//go:embed embedded/wintun.dll.gz
var embeddedWintunGz []byte

const embeddedXrayVersion = "26.3.27"

func extractGzAsset(gzData []byte, target string, minSize int64) error {
	if info, err := os.Stat(target); err == nil && info.Size() > minSize {
		return nil
	}
	gzr, err := gzip.NewReader(bytes.NewReader(gzData))
	if err != nil {
		return fmt.Errorf("open embedded asset gzip: %w", err)
	}
	defer gzr.Close()

	tmp := target + ".tmp"
	f, err := os.OpenFile(tmp, os.O_CREATE|os.O_WRONLY|os.O_TRUNC, 0o755)
	if err != nil {
		return fmt.Errorf("create temp asset: %w", err)
	}
	if _, err := io.Copy(f, gzr); err != nil {
		f.Close()
		_ = os.Remove(tmp)
		return fmt.Errorf("extract asset: %w", err)
	}
	if err := f.Close(); err != nil {
		_ = os.Remove(tmp)
		return err
	}
	if err := os.Rename(tmp, target); err != nil {
		_ = os.Remove(tmp)
		return fmt.Errorf("finalize asset: %w", err)
	}
	return nil
}

// EnsureEmbeddedXray extracts both the embedded Xray-core binary and wintun.dll
// into %LOCALAPPDATA%\G2RayControl\bin\ so TUN mode and proxy mode work standalone.
func EnsureEmbeddedXray() (string, error) {
	localAppData := os.Getenv("LOCALAPPDATA")
	if localAppData == "" {
		home, err := os.UserHomeDir()
		if err != nil {
			return "", err
		}
		localAppData = filepath.Join(home, "AppData", "Local")
	}
	binDir := filepath.Join(localAppData, "G2RayControl", "bin")
	if err := os.MkdirAll(binDir, 0o700); err != nil {
		return "", fmt.Errorf("create bin dir: %w", err)
	}

	xrayTarget := filepath.Join(binDir, fmt.Sprintf("xray-%s.exe", embeddedXrayVersion))
	if err := extractGzAsset(embeddedXrayGz, xrayTarget, 10*1024*1024); err != nil {
		return "", fmt.Errorf("extract xray: %w", err)
	}

	wintunTarget := filepath.Join(binDir, "wintun.dll")
	if err := extractGzAsset(embeddedWintunGz, wintunTarget, 100*1024); err != nil {
		return "", fmt.Errorf("extract wintun.dll: %w", err)
	}
	return xrayTarget, nil
}
