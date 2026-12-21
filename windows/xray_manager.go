package main

import (
	"bytes"
	"context"
	"encoding/json"
	"errors"
	"fmt"
	"net/http"
	"net/url"
	"os"
	"os/exec"
	"path/filepath"
	"strings"
	"sync"
	"syscall"
	"time"
)

const (
	SocksPort = 10808
	HTTPPort  = 10809
	APIPort   = 10085
)

type XrayManager struct {
	mu           sync.Mutex
	store        *Store
	gh           *GitHubClient
	sysProxy     *SysProxyManager
	xrayPath     string
	state        VpnStateSnapshot
	cmd          *exec.Cmd
	configPath   string
	connectCtx   context.Context
	connectCancel context.CancelFunc
	statsCancel  context.CancelFunc
	stopTimer    *time.Timer
	currentNodes []NodeInput
	activeTunIdx int
}

func NewXrayManager(store *Store, gh *GitHubClient, sysProxy *SysProxyManager) *XrayManager {
	xrayPath, err := EnsureEmbeddedXray()
	if err != nil {
		xrayPath = resolveXrayBinary()
	}
	return &XrayManager{
		store:    store,
		gh:       gh,
		sysProxy: sysProxy,
		xrayPath: xrayPath,
		state: VpnStateSnapshot{
			Status:    StatusDisconnected,
			SocksPort: SocksPort,
			HTTPPort:  HTTPPort,
		},
	}
}

func resolveXrayBinary() string {
	exe, err := os.Executable()
	if err == nil {
		dir := filepath.Dir(exe)
		cand := filepath.Join(dir, "xray.exe")
		if _, err := os.Stat(cand); err == nil {
			return cand
		}
		candRel := filepath.Join(dir, "release", "xray.exe")
		if _, err := os.Stat(candRel); err == nil {
			return candRel
		}
	}
	if cwd, err := os.Getwd(); err == nil {
		for _, p := range []string{
			filepath.Join(cwd, "xray.exe"),
			filepath.Join(cwd, "release", "xray.exe"),
		} {
			if _, err := os.Stat(p); err == nil {
				return p
			}
		}
	}
	if found, err := exec.LookPath("xray.exe"); err == nil {
		return found
	}
	return "xray.exe"
}

func (m *XrayManager) GetState() VpnStateSnapshot {
	m.mu.Lock()
	defer m.mu.Unlock()
	st := m.state
	st.SystemProxyActive = m.sysProxy.IsActive()
	st.SocksPort = SocksPort
	st.HTTPPort = HTTPPort
	return st
}

func (m *XrayManager) setState(fn func(s *VpnStateSnapshot)) {
	m.mu.Lock()
	defer m.mu.Unlock()
	fn(&m.state)
}

func (m *XrayManager) ConnectNodes(nodes []NodeInput) {
	if len(nodes) == 0 {
		m.setState(func(s *VpnStateSnapshot) {
			s.Status = StatusDisconnected
			s.LastError = "حداقل یک سرور برای اتصال لازم است"
		})
		return
	}

	m.mu.Lock()
	if m.stopTimer != nil {
		m.stopTimer.Stop()
		m.stopTimer = nil
	}
	if m.connectCancel != nil {
		m.connectCancel()
	}
	ctx, cancel := context.WithCancel(context.Background())
	m.connectCtx = ctx
	m.connectCancel = cancel
	m.currentNodes = append([]NodeInput(nil), nodes...)
	m.state.PendingStopAtMillis = nil
	m.state.PendingStopCodespaceName = ""
	m.state.LastError = ""
	m.state.PingMs = nil
	m.mu.Unlock()

	go m.connectFlow(ctx, nodes)
}

func (m *XrayManager) connectFlow(ctx context.Context, nodes []NodeInput) {
	m.stopProcessAndProxy()
	settings := m.store.GetSettings()
	startTime := time.Now()
	label := nodes[0].CodespaceName
	if len(nodes) > 1 {
		label = fmt.Sprintf("بالانسر (%d سرور)", len(nodes))
	}

	m.setState(func(s *VpnStateSnapshot) {
		s.Status = StatusStartingCodespace
		s.ActiveCodespaceName = nodes[0].CodespaceName
		s.ActiveDomain = nodes[0].Domain
		s.StatusMessage = fmt.Sprintf("در حال بررسی وضعیت %s...", label)
		s.LastError = ""
		s.PingMs = nil
		s.UplinkBytesPerSec = 0
		s.DownlinkBytesPerSec = 0
		s.TotalUplinkBytes = 0
		s.TotalDownlinkBytes = 0
	})

	resolved := make([]G2RayNodeConfig, len(nodes))
	var wg sync.WaitGroup
	var firstErr error
	var errMu sync.Mutex

	for i, node := range nodes {
		wg.Add(1)
		go func(idx int, n NodeInput) {
			defer wg.Done()
			cfg, err := m.prepareNode(ctx, n, settings)
			if err != nil {
				errMu.Lock()
				if firstErr == nil {
					firstErr = err
				}
				errMu.Unlock()
				return
			}
			resolved[idx] = cfg
		}(i, node)
	}
	wg.Wait()

	if ctx.Err() != nil {
		return
	}
	if firstErr != nil {
		m.stopProcessAndProxy()
		m.setState(func(s *VpnStateSnapshot) {
			s.Status = StatusDisconnected
			s.StatusMessage = ""
			s.LastError = firstErr.Error()
		})
		return
	}

	m.setState(func(s *VpnStateSnapshot) {
		s.Status = StatusConnecting
		s.StatusMessage = "در حال برقراری تونل امن Xray..."
	})

	if _, err := os.Stat(m.xrayPath); err != nil {
		m.setState(func(s *VpnStateSnapshot) {
			s.Status = StatusDisconnected
			s.LastError = fmt.Sprintf("فایل xray.exe یافت نشد (%s)", m.xrayPath)
		})
		return
	}

	var uplink PhysicalUplink
	if settings.TunMode {
		if !IsElevated() {
			m.setState(func(s *VpnStateSnapshot) {
				s.Status = StatusDisconnected
				s.StatusMessage = ""
				s.LastError = "حالت TUN نیاز به دسترسی مدیر (Administrator) دارد؛ روی دکمه «اجرا با دسترسی مدیر» کلیک کنید."
			})
			return
		}
		var err error
		uplink, err = DetectPhysicalUplink()
		if err != nil {
			m.setState(func(s *VpnStateSnapshot) {
				s.Status = StatusDisconnected
				s.StatusMessage = ""
				s.LastError = err.Error()
			})
			return
		}
	}

	relayURI := ""
	if settings.RelayEnabled {
		relayURI = m.store.GetActiveRelayURI()
	}
	configBytes, err := BuildXrayConfig(resolved, settings.RelayEnabled, relayURI, settings.AllowLan, settings.TunMode, uplink)
	if err != nil {
		m.setState(func(s *VpnStateSnapshot) {
			s.Status = StatusDisconnected
			s.LastError = err.Error()
		})
		return
	}

	tmpPath := filepath.Join(os.TempDir(), "g2ray-windows-xray.json")
	if err := os.WriteFile(tmpPath, configBytes, 0o600); err != nil {
		m.setState(func(s *VpnStateSnapshot) {
			s.Status = StatusDisconnected
			s.LastError = "خطا در ذخیره فایل کانفیگ موقت: " + err.Error()
		})
		return
	}

	var stderrBuf bytes.Buffer
	cmd := exec.Command(m.xrayPath, "run", "-c", tmpPath)
	cmd.Dir = filepath.Dir(m.xrayPath) // Ensures xray.exe finds wintun.dll next to itself
	cmd.Stderr = &stderrBuf
	cmd.SysProcAttr = &syscall.SysProcAttr{
		HideWindow:    true,
		CreationFlags: 0x08000000, // CREATE_NO_WINDOW
	}
	if err := cmd.Start(); err != nil {
		m.setState(func(s *VpnStateSnapshot) {
			s.Status = StatusDisconnected
			s.LastError = "خطا در اجرای هسته Xray: " + err.Error()
		})
		return
	}

	exitCh := make(chan error, 1)
	go func() {
		exitCh <- cmd.Wait()
	}()

	// Wait briefly to detect immediate startup errors (bad port, Wintun error, bad relay URI, etc.)
	startupWait := 650 * time.Millisecond
	if settings.TunMode {
		startupWait = 1100 * time.Millisecond
	}
	select {
	case err := <-exitCh:
		detail := strings.TrimSpace(stderrBuf.String())
		if len(detail) > 220 {
			detail = detail[len(detail)-220:]
		}
		if detail == "" && err != nil {
			detail = err.Error()
		}
		m.setState(func(s *VpnStateSnapshot) {
			s.Status = StatusDisconnected
			s.LastError = "هسته Xray متوقف شد: " + detail
		})
		return
	case <-time.After(startupWait):
	}

	if ctx.Err() != nil {
		_ = cmd.Process.Kill()
		return
	}

	m.mu.Lock()
	m.cmd = cmd
	m.configPath = tmpPath
	m.mu.Unlock()

	if settings.TunMode {
		// Configure g2ray-tun IPv4 address, MTU, DNS, and /1 split routes so 100% of system traffic enters the tunnel
		tunIdx, err := ConfigureTunInterface(tunInterfaceName)
		if err != nil {
			CleanupTunRoutes(tunIdx)
			_ = cmd.Process.Kill()
			m.mu.Lock()
			m.cmd = nil
			m.configPath = ""
			m.activeTunIdx = 0
			m.mu.Unlock()
			_ = os.Remove(tmpPath)
			m.setState(func(s *VpnStateSnapshot) {
				s.Status = StatusDisconnected
				s.StatusMessage = ""
				s.TunActive = false
				s.LastError = "تنظیم مسیرهای شبکه TUN انجام نشد: " + err.Error()
			})
			return
		}
		m.mu.Lock()
		m.activeTunIdx = tunIdx
		m.mu.Unlock()

		// In TUN mode all system traffic goes through Wintun; clear any proxy (including stale 3rd-party ones like 2080)
		_ = m.sysProxy.Restore()
		_ = m.sysProxy.ForceDisable()
	} else if settings.SystemProxyEnabled {
		if err := m.sysProxy.Enable(fmt.Sprintf("127.0.0.1:%d", HTTPPort)); err != nil {
			m.setState(func(s *VpnStateSnapshot) {
				s.LastError = "اتصال برقرار شد اما تنظیم پروکسی ویندوز انجام نشد: " + err.Error()
			})
		}
	}

	if elapsed := time.Since(startTime); elapsed < 750*time.Millisecond {
		time.Sleep(750*time.Millisecond - elapsed)
	}

	msg := "تونل Xray فعال است"
	if settings.TunMode {
		msg = fmt.Sprintf("تونل کامل سیستم (TUN) فعال است • %s", uplink.Name)
	}
	if len(resolved) > 1 {
		msg = fmt.Sprintf("بالانسر هوشمند (%d سرور)", len(resolved))
		if settings.TunMode {
			msg += " • TUN"
		}
	}
	if settings.RelayEnabled && relayURI != "" {
		msg += " • با واسط"
	}

	m.setState(func(s *VpnStateSnapshot) {
		s.Status = StatusConnected
		s.StatusMessage = msg
		s.LanActive = settings.AllowLan
		s.TunActive = settings.TunMode
		s.SystemProxyActive = m.sysProxy.IsActive()
		s.PendingStopAtMillis = nil
		s.PendingStopCodespaceName = ""
	})

	m.startStatsLoop()

	// Automatically measure real tunnel latency shortly after connecting
	go func() {
		time.Sleep(1200 * time.Millisecond)
		if m.GetState().Status == StatusConnected {
			_, _ = m.MeasurePing()
		}
	}()

	// Monitor unexpected crash
	go func() {
		err := <-exitCh
		m.mu.Lock()
		isCurrent := m.cmd == cmd
		if isCurrent {
			m.cmd = nil
		}
		m.mu.Unlock()
		if isCurrent {
			_ = m.sysProxy.Restore()
			detail := strings.TrimSpace(stderrBuf.String())
			if len(detail) > 200 {
				detail = detail[len(detail)-200:]
			}
			if detail == "" && err != nil {
				detail = err.Error()
			}
			m.setState(func(s *VpnStateSnapshot) {
				if s.Status == StatusConnected {
					s.Status = StatusDisconnected
					s.StatusMessage = ""
					s.LastError = "اتصال Xray قطع شد: " + detail
					s.SystemProxyActive = false
					s.TunActive = false
					s.LanActive = false
				}
			})
		}
	}()
}

func (m *XrayManager) prepareNode(ctx context.Context, node NodeInput, settings AppSettings) (G2RayNodeConfig, error) {
	csInfo, err := m.gh.GetCodespace(node.Token, node.CodespaceName)
	if err != nil {
		return G2RayNodeConfig{}, err
	}
	if !csInfo.IsAvailable {
		m.setState(func(s *VpnStateSnapshot) {
			s.StatusMessage = fmt.Sprintf("در حال راه‌اندازی %s...", node.CodespaceName)
		})
		if csInfo.IsShutdown {
			if err := m.gh.StartCodespace(node.Token, node.CodespaceName); err != nil {
				return G2RayNodeConfig{}, err
			}
		}
		ready := false
		for attempt := 1; attempt <= 30; attempt++ {
			select {
			case <-ctx.Done():
				return G2RayNodeConfig{}, ctx.Err()
			case <-time.After(3 * time.Second):
			}
			csInfo, err = m.gh.GetCodespace(node.Token, node.CodespaceName)
			if err != nil {
				return G2RayNodeConfig{}, err
			}
			if csInfo.IsAvailable {
				ready = true
				break
			}
			m.setState(func(s *VpnStateSnapshot) {
				s.StatusMessage = fmt.Sprintf("در حال آماده‌سازی سرور (%d ثانیه)...", attempt*3)
			})
		}
		if !ready {
			return G2RayNodeConfig{}, fmt.Errorf("زمان آماده‌سازی %s به پایان رسید", node.CodespaceName)
		}
		m.setState(func(s *VpnStateSnapshot) {
			s.StatusMessage = fmt.Sprintf("بررسی آماده بودن سرویس Xray روی %s...", node.CodespaceName)
		})
		if settings.RelayEnabled {
			time.Sleep(4 * time.Second)
		} else {
			for i := 0; i < 7; i++ {
				if m.gh.CheckPort8080(node.CodespaceName).Status == "ready" {
					break
				}
				select {
				case <-ctx.Done():
					return G2RayNodeConfig{}, ctx.Err()
				case <-time.After(2500 * time.Millisecond):
				}
			}
		}
	}

	meta := m.gh.FetchRepoXrayMeta(node.Token, node.RepoFullName)
	uid := strings.TrimSpace(node.KnownUUID)
	if uid == "" {
		uid = m.store.GetCodespaceUUID(node.CodespaceName)
	}
	if uid == "" && meta.UUID != "" {
		uid = meta.UUID
		m.store.SetCodespaceUUID(node.CodespaceName, uid)
	}
	if uid == "" {
		return G2RayNodeConfig{}, fmt.Errorf("شناسه UUID سرور %s یافت نشد؛ از تنظیمات سرور وارد کنید", node.CodespaceName)
	}

	mode := settings.XhttpMode
	if mode == "" || mode == "auto" {
		mode = "packet-up"
	}
	return G2RayNodeConfig{
		Domain:    node.Domain,
		UUID:      uid,
		XhttpMode: mode,
	}, nil
}

func (m *XrayManager) startStatsLoop() {
	m.mu.Lock()
	if m.statsCancel != nil {
		m.statsCancel()
	}
	ctx, cancel := context.WithCancel(context.Background())
	m.statsCancel = cancel
	m.mu.Unlock()

	go func() {
		ticker := time.NewTicker(2500 * time.Millisecond)
		defer ticker.Stop()
		for {
			select {
			case <-ctx.Done():
				return
			case <-ticker.C:
				up, down, ok := m.queryTrafficDelta()
				if !ok {
					continue
				}
				m.setState(func(s *VpnStateSnapshot) {
					s.UplinkBytesPerSec = (up * 10) / 25
					s.DownlinkBytesPerSec = (down * 10) / 25
					s.TotalUplinkBytes += up
					s.TotalDownlinkBytes += down
				})
			}
		}
	}()
}

func (m *XrayManager) queryTrafficDelta() (int64, int64, bool) {
	cmd := exec.Command(m.xrayPath, "api", "statsquery", fmt.Sprintf("--server=127.0.0.1:%d", APIPort), "-reset")
	cmd.SysProcAttr = &syscall.SysProcAttr{
		HideWindow:    true,
		CreationFlags: 0x08000000,
	}
	out, err := cmd.Output()
	if err != nil {
		return 0, 0, false
	}
	var parsed struct {
		Stat []struct {
			Name  string `json:"name"`
			Value int64  `json:"value,string"`
		} `json:"stat"`
	}
	// Handle both string and number values for Xray API JSON
	if err := json.Unmarshal(out, &parsed); err != nil {
		var alt struct {
			Stat []struct {
				Name  string `json:"name"`
				Value int64  `json:"value"`
			} `json:"stat"`
		}
		if err2 := json.Unmarshal(out, &alt); err2 != nil {
			return 0, 0, false
		}
		var up, down int64
		for _, s := range alt.Stat {
			if strings.Contains(s.Name, "outbound>>>g2ray-exit") {
				if strings.HasSuffix(s.Name, ">>>uplink") {
					up += s.Value
				} else if strings.HasSuffix(s.Name, ">>>downlink") {
					down += s.Value
				}
			}
		}
		return up, down, true
	}
	var up, down int64
	for _, s := range parsed.Stat {
		if strings.Contains(s.Name, "outbound>>>g2ray-exit") {
			if strings.HasSuffix(s.Name, ">>>uplink") {
				up += s.Value
			} else if strings.HasSuffix(s.Name, ">>>downlink") {
				down += s.Value
			}
		}
	}
	return up, down, true
}

func (m *XrayManager) MeasurePing() (int64, error) {
	m.setState(func(s *VpnStateSnapshot) { s.IsPinging = true })
	defer m.setState(func(s *VpnStateSnapshot) { s.IsPinging = false })

	proxyURL, _ := url.Parse(fmt.Sprintf("http://127.0.0.1:%d", HTTPPort))
	client := &http.Client{
		Timeout: 8 * time.Second,
		Transport: &http.Transport{
			Proxy: http.ProxyURL(proxyURL),
		},
	}
	start := time.Now()
	resp, err := client.Get("https://www.google.com/generate_204")
	if err != nil {
		m.setState(func(s *VpnStateSnapshot) { s.PingMs = nil })
		return -1, err
	}
	resp.Body.Close()
	ms := time.Since(start).Milliseconds()
	m.setState(func(s *VpnStateSnapshot) {
		val := ms
		s.PingMs = &val
	})
	return ms, nil
}

func (m *XrayManager) Disconnect() {
	m.mu.Lock()
	if m.connectCancel != nil {
		m.connectCancel()
		m.connectCancel = nil
	}
	nodes := append([]NodeInput(nil), m.currentNodes...)
	m.mu.Unlock()

	m.stopProcessAndProxy()

	settings := m.store.GetSettings()
	if settings.AutoStopOnDisconnect && len(nodes) > 0 {
		graceMins := settings.GraceStopMinutes
		stopAt := time.Now().Add(time.Duration(graceMins) * time.Minute).UnixMilli()
		label := nodes[0].CodespaceName
		if len(nodes) > 1 {
			label = fmt.Sprintf("%d سرور", len(nodes))
		}
		m.mu.Lock()
		if m.stopTimer != nil {
			m.stopTimer.Stop()
		}
		m.stopTimer = time.AfterFunc(time.Duration(graceMins)*time.Minute, func() {
			for _, n := range nodes {
				_ = m.gh.StopCodespace(n.Token, n.CodespaceName)
			}
			m.mu.Lock()
			m.currentNodes = nil
			m.stopTimer = nil
			m.state.PendingStopAtMillis = nil
			m.state.PendingStopCodespaceName = ""
			m.mu.Unlock()
		})
		m.state = VpnStateSnapshot{
			Status:                   StatusDisconnected,
			PendingStopAtMillis:      &stopAt,
			PendingStopCodespaceName: label,
			SocksPort:                SocksPort,
			HTTPPort:                 HTTPPort,
		}
		m.mu.Unlock()
		return
	}

	m.mu.Lock()
	m.currentNodes = nil
	m.state = VpnStateSnapshot{
		Status:    StatusDisconnected,
		SocksPort: SocksPort,
		HTTPPort:  HTTPPort,
	}
	m.mu.Unlock()
}

func (m *XrayManager) StopServerNow() {
	m.mu.Lock()
	if m.connectCancel != nil {
		m.connectCancel()
		m.connectCancel = nil
	}
	if m.stopTimer != nil {
		m.stopTimer.Stop()
		m.stopTimer = nil
	}
	nodes := append([]NodeInput(nil), m.currentNodes...)
	m.currentNodes = nil
	m.state.Status = StatusStopping
	m.state.StatusMessage = "در حال توقف فوری سرور..."
	m.mu.Unlock()

	m.stopProcessAndProxy()
	for _, n := range nodes {
		_ = m.gh.StopCodespace(n.Token, n.CodespaceName)
	}
	m.setState(func(s *VpnStateSnapshot) {
		*s = VpnStateSnapshot{
			Status:    StatusDisconnected,
			SocksPort: SocksPort,
			HTTPPort:  HTTPPort,
		}
	})
}

func (m *XrayManager) Shutdown() {
	m.mu.Lock()
	if m.connectCancel != nil {
		m.connectCancel()
		m.connectCancel = nil
	}
	if m.stopTimer != nil {
		m.stopTimer.Stop()
		m.stopTimer = nil
	}
	m.mu.Unlock()
	m.stopProcessAndProxy()
}

func (m *XrayManager) stopProcessAndProxy() {
	m.mu.Lock()
	if m.statsCancel != nil {
		m.statsCancel()
		m.statsCancel = nil
	}
	cmd := m.cmd
	m.cmd = nil
	cfgPath := m.configPath
	m.configPath = ""
	tunIdx := m.activeTunIdx
	m.activeTunIdx = 0
	m.mu.Unlock()

	if tunIdx > 0 {
		CleanupTunRoutes(tunIdx)
	}
	if cmd != nil && cmd.Process != nil {
		_ = cmd.Process.Kill()
	}
	if cfgPath != "" {
		_ = os.Remove(cfgPath)
	}
	_ = m.sysProxy.Restore()
}

func BuildXrayConfig(nodes []G2RayNodeConfig, useRelay bool, relayURI string, allowLan bool, tunMode bool, uplink PhysicalUplink) ([]byte, error) {
	if len(nodes) == 0 {
		return nil, errors.New("حداقل یک سرور برای اتصال لازم است")
	}
	var relayOutbound map[string]any
	if useRelay && strings.TrimSpace(relayURI) != "" {
		var err error
		relayOutbound, err = ParseVlessToOutbound(relayURI, "relay-hop")
		if err != nil {
			return nil, err
		}
	}

	isBalanced := len(nodes) > 1
	outbounds := make([]any, 0, len(nodes)+2)

	for idx, n := range nodes {
		tag := "g2ray-exit"
		if isBalanced {
			tag = fmt.Sprintf("g2ray-exit-%d", idx)
		}
		xhttp := map[string]any{
			"host": n.Domain,
			"path": "/",
			"mode": n.XhttpMode,
		}
		if n.XhttpMode == "packet-up" {
			xhttp["extra"] = map[string]any{
				"scMinPostsIntervalMs": 1,
				"scMaxEachPostBytes":   1000000,
			}
		}
		stream := map[string]any{
			"network":  "xhttp",
			"security": "tls",
			"tlsSettings": map[string]any{
				"serverName":  n.Domain,
				"fingerprint": "chrome",
				"alpn":        []string{"h2", "http/1.1"},
			},
			"xhttpSettings": xhttp,
		}
		sockopt := map[string]any{}
		if relayOutbound != nil {
			sockopt["dialerProxy"] = "relay-hop"
		} else if tunMode && uplink.Name != "" {
			// Bind Xray's own outbound socket to physical NIC so it bypasses g2ray-tun
			sockopt["interface"] = uplink.Name
		}
		if len(sockopt) > 0 {
			stream["sockopt"] = sockopt
		}
		outbounds = append(outbounds, map[string]any{
			"tag":      tag,
			"protocol": "vless",
			"settings": map[string]any{
				"vnext": []any{
					map[string]any{
						"address": n.Domain,
						"port":    443,
						"users": []any{
							map[string]any{
								"id":         n.UUID,
								"encryption": "none",
								"level":      8,
							},
						},
					},
				},
			},
			"streamSettings": stream,
		})
	}

	if relayOutbound != nil {
		if tunMode && uplink.Name != "" {
			stream, ok := relayOutbound["streamSettings"].(map[string]any)
			if !ok {
				stream = map[string]any{}
				relayOutbound["streamSettings"] = stream
			}
			sockopt, ok := stream["sockopt"].(map[string]any)
			if !ok {
				sockopt = map[string]any{}
				stream["sockopt"] = sockopt
			}
			// Bind outermost relay-hop socket to physical NIC so it bypasses g2ray-tun
			sockopt["interface"] = uplink.Name
		}
		outbounds = append(outbounds, relayOutbound)
	}
	directSockopt := map[string]any{
		"domainStrategy": "UseIPv4",
	}
	if tunMode && uplink.Name != "" {
		directSockopt["interface"] = uplink.Name
	}
	outbounds = append(outbounds, map[string]any{
		"tag":      "direct",
		"protocol": "freedom",
		"streamSettings": map[string]any{
			"sockopt": directSockopt,
		},
	})

	listenHost := "127.0.0.1"
	if allowLan {
		listenHost = "0.0.0.0"
	}

	sniffing := map[string]any{
		"enabled":      true,
		"destOverride": []string{"http", "tls", "quic"},
	}

	inbounds := make([]any, 0, 4)
	if tunMode {
		// Exact Xray 26.3.27 proxy/tun/config.proto schema (name, MTU, userLevel).
		// Interface IP, DNS, and /1 split routes are configured directly by tun_windows.go.
		inbounds = append(inbounds, map[string]any{
			"tag":      "tun-in",
			"protocol": "tun",
			"settings": map[string]any{
				"name":      tunInterfaceName,
				"MTU":       1500,
				"userLevel": 8,
			},
			"sniffing": sniffing,
		})
	}
	inbounds = append(inbounds,
		map[string]any{
			"tag":      "api-in",
			"port":     APIPort,
			"listen":   "127.0.0.1",
			"protocol": "dokodemo-door",
			"settings": map[string]any{
				"address": "127.0.0.1",
			},
		},
		map[string]any{
			"tag":      "socks-in",
			"port":     SocksPort,
			"listen":   listenHost,
			"protocol": "socks",
			"settings": map[string]any{
				"auth":      "noauth",
				"udp":       true,
				"userLevel": 8,
			},
			"sniffing": sniffing,
		},
		map[string]any{
			"tag":      "http-in",
			"port":     HTTPPort,
			"listen":   listenHost,
			"protocol": "http",
			"settings": map[string]any{
				"userLevel": 8,
			},
		},
	)

	inboundTags := []string{"socks-in", "http-in"}
	if tunMode {
		inboundTags = []string{"tun-in", "socks-in", "http-in"}
	}
	proxyRule := map[string]any{
		"type":       "field",
		"inboundTag": inboundTags,
	}
	if isBalanced {
		proxyRule["balancerTag"] = "g2ray-balancer"
	} else {
		proxyRule["outboundTag"] = "g2ray-exit"
	}

	rules := []any{
		map[string]any{
			"type":        "field",
			"inboundTag":  []string{"api-in"},
			"outboundTag": "api",
		},
	}
	if tunMode {
		// Bootstrap DNS used solely by Xray itself (bound to physical NIC) so
		// resolving Codespace/Relay domains never deadlocks on the TUN interface.
		rules = append(rules, map[string]any{
			"type":        "field",
			"inboundTag":  []string{"dns-out"},
			"outboundTag": "direct",
		})
	}
	rules = append(rules, proxyRule)

	routing := map[string]any{
		"domainStrategy": "AsIs",
		"rules":          rules,
	}
	if isBalanced {
		routing["balancers"] = []any{
			map[string]any{
				"tag":      "g2ray-balancer",
				"selector": []string{"g2ray-exit-"},
				"strategy": map[string]any{"type": "leastPing"},
			},
		}
	}

	cfg := map[string]any{
		"stats": map[string]any{},
		"api": map[string]any{
			"tag":      "api",
			"services": []string{"StatsService"},
		},
		"log": map[string]any{
			"loglevel": "warning",
		},
		"policy": map[string]any{
			"levels": map[string]any{
				"8": map[string]any{
					"handshake":    4,
					"connIdle":     300,
					"uplinkOnly":   1,
					"downlinkOnly": 1,
				},
			},
			"system": map[string]any{
				"statsOutboundUplink":   true,
				"statsOutboundDownlink": true,
			},
		},
		"inbounds":  inbounds,
		"outbounds": outbounds,
		"routing":   routing,
	}

	if tunMode {
		dnsServers := []string{"1.1.1.1", "8.8.8.8"}
		if uplink.Gateway != "" && uplink.Gateway != "1.1.1.1" && uplink.Gateway != "8.8.8.8" {
			dnsServers = append(dnsServers, uplink.Gateway)
		}
		cfg["dns"] = map[string]any{
			"tag":           "dns-out",
			"servers":       dnsServers,
			"queryStrategy": "UseIPv4",
		}
	}

	if isBalanced {
		cfg["observatory"] = map[string]any{
			"subjectSelector":   []string{"g2ray-exit-"},
			"probeURL":          "https://www.google.com/generate_204",
			"probeInterval":     "60s",
			"enableConcurrency": true,
		}
	}

	return json.MarshalIndent(cfg, "", "  ")
}
