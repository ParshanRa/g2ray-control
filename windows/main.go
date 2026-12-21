package main

import (
	"context"
	"embed"
	"encoding/json"
	"flag"
	"fmt"
	"io/fs"
	"net"
	"net/http"
	"os"
	"os/exec"
	"os/signal"
	"path/filepath"
	"runtime"
	"strings"
	"sync"
	"syscall"
	"time"

	"github.com/jchv/go-webview2"
)

//go:embed ui/*
var uiFS embed.FS

type Server struct {
	store      *Store
	gh         *GitHubClient
	sysProxy   *SysProxyManager
	xray       *XrayManager
	httpServer *http.Server
	shutdownCh chan struct{}
	once       sync.Once
}

func (s *Server) triggerShutdown() {
	s.once.Do(func() {
		close(s.shutdownCh)
	})
}

func writeJSON(w http.ResponseWriter, status int, v any) {
	w.Header().Set("Content-Type", "application/json; charset=utf-8")
	w.Header().Set("Cache-Control", "no-store")
	w.WriteHeader(status)
	_ = json.NewEncoder(w).Encode(v)
}

func writeErr(w http.ResponseWriter, status int, msg string) {
	writeJSON(w, status, map[string]any{"error": msg})
}

func readJSON(r *http.Request, dst any) error {
	defer r.Body.Close()
	return json.NewDecoder(r.Body).Decode(dst)
}

func (s *Server) routes() http.Handler {
	mux := http.NewServeMux()

	// Embedded UI static files
	sub, _ := fs.Sub(uiFS, "ui")
	mux.Handle("/", http.FileServer(http.FS(sub)))

	// App state snapshot
	mux.HandleFunc("/api/state", func(w http.ResponseWriter, r *http.Request) {
		active := s.store.GetActiveAccount()
		activeID := ""
		selectedCS := ""
		if active != nil {
			activeID = active.ID
			selectedCS = s.store.GetSelectedCodespace(active.ID)
		}
		writeJSON(w, 200, map[string]any{
			"vpn":                s.xray.GetState(),
			"accounts":           s.store.GetPublicAccounts(),
			"activeAccountId":    activeID,
			"selectedCodespace":  selectedCS,
			"relays":             s.store.GetRelays(),
			"activeRelayId":      s.store.GetActiveRelayID(),
			"settings":           s.store.GetSettings(),
			"lanIps":             GetLocalLanIPv4Addresses(),
			"regions":            AllRegions,
			"socksPort":          SocksPort,
			"httpPort":           HTTPPort,
			"isAdmin":            IsElevated(),
		})
	})

	mux.HandleFunc("/api/lan-ips", func(w http.ResponseWriter, r *http.Request) {
		writeJSON(w, 200, map[string]any{"lanIps": GetLocalLanIPv4Addresses()})
	})

	// Accounts
	mux.HandleFunc("/api/accounts", func(w http.ResponseWriter, r *http.Request) {
		switch r.Method {
		case "GET":
			writeJSON(w, 200, map[string]any{
				"accounts":        s.store.GetPublicAccounts(),
				"activeAccountId": s.store.GetActiveAccountID(),
			})
		case "POST":
			var req struct {
				Label string `json:"label"`
				Token string `json:"token"`
			}
			if err := readJSON(r, &req); err != nil {
				writeErr(w, 400, "درخواست نامعتبر است")
				return
			}
			tok := strings.TrimSpace(req.Token)
			if tok == "" {
				writeErr(w, 400, "توکن گیت‌هاب الزامی است")
				return
			}
			login, err := s.gh.ValidateToken(tok)
			if err != nil {
				writeErr(w, 400, err.Error())
				return
			}
			acc := s.store.SaveAccount(req.Label, login, tok)
			writeJSON(w, 200, map[string]any{
				"account": PublicAccount{
					ID:       acc.ID,
					Label:    acc.Label,
					Username: acc.Username,
					HasToken: true,
				},
				"accounts":        s.store.GetPublicAccounts(),
				"activeAccountId": s.store.GetActiveAccountID(),
			})
		case "DELETE":
			id := r.URL.Query().Get("id")
			if id == "" {
				writeErr(w, 400, "شناسه حساب الزامی است")
				return
			}
			s.store.RemoveAccount(id)
			writeJSON(w, 200, map[string]any{
				"accounts":        s.store.GetPublicAccounts(),
				"activeAccountId": s.store.GetActiveAccountID(),
			})
		default:
			writeErr(w, 405, "Method not allowed")
		}
	})

	mux.HandleFunc("/api/accounts/active", func(w http.ResponseWriter, r *http.Request) {
		var req struct {
			AccountID string `json:"accountId"`
		}
		if err := readJSON(r, &req); err != nil {
			writeErr(w, 400, "درخواست نامعتبر است")
			return
		}
		s.store.SetActiveAccountID(req.AccountID)
		writeJSON(w, 200, map[string]any{"activeAccountId": s.store.GetActiveAccountID()})
	})

	// Usage calibration
	mux.HandleFunc("/api/usage", func(w http.ResponseWriter, r *http.Request) {
		if r.Method != "POST" {
			writeErr(w, 405, "Method not allowed")
			return
		}
		var req struct {
			AccountID string  `json:"accountId"`
			Hours     float64 `json:"hours"`
		}
		if err := readJSON(r, &req); err != nil {
			writeErr(w, 400, "درخواست نامعتبر است")
			return
		}
		id := req.AccountID
		if id == "" {
			id = s.store.GetActiveAccountID()
		}
		if id == "" {
			writeErr(w, 400, "حسابی انتخاب نشده است")
			return
		}
		s.store.SetLocalUsage(id, req.Hours)
		writeJSON(w, 200, map[string]any{"usedCoreHours": s.store.GetLocalUsage(id)})
	})

	// Codespaces for active account
	mux.HandleFunc("/api/codespaces", func(w http.ResponseWriter, r *http.Request) {
		acc := s.store.GetActiveAccount()
		if acc == nil {
			writeJSON(w, 200, map[string]any{
				"codespaces": []CodespaceInfo{},
				"usage":      UsageInfo{UsedCoreHours: 0, LimitCoreHours: 120, Source: "local_estimate"},
			})
			return
		}
		list, err := s.gh.ListCodespaces(acc.Token)
		if err != nil {
			writeErr(w, 502, err.Error())
			return
		}
		activeCores := 0
		for i := range list {
			list[i].HasSavedUUID = s.store.GetCodespaceUUID(list[i].Name) != ""
			if list[i].IsAvailable {
				activeCores += list[i].CPUs
			}
		}
		sel := s.store.GetSelectedCodespace(acc.ID)
		foundSel := false
		for _, cs := range list {
			if cs.Name == sel {
				foundSel = true
				break
			}
		}
		if !foundSel && len(list) > 0 {
			sel = list[0].Name
			s.store.SetSelectedCodespace(acc.ID, sel)
		}
		usage := UsageInfo{LimitCoreHours: 120, ActiveCores: activeCores}
		if apiHrs, ok := s.gh.FetchMonthlyUsage(acc.Token, acc.Username); ok {
			s.store.SetLocalUsage(acc.ID, apiHrs)
			usage.UsedCoreHours = apiHrs
			usage.Source = "github_api"
		} else {
			usage.UsedCoreHours = s.store.GetLocalUsage(acc.ID)
			usage.Source = "local_estimate"
		}
		writeJSON(w, 200, map[string]any{
			"codespaces":        list,
			"selectedCodespace": sel,
			"usage":             usage,
		})
	})

	// All accounts codespaces (for balancer)
	mux.HandleFunc("/api/codespaces/all", func(w http.ResponseWriter, r *http.Request) {
		accounts := s.store.GetAccounts()
		type accNodes struct {
			Account    PublicAccount   `json:"account"`
			Codespaces []CodespaceInfo `json:"codespaces"`
			UsedHours  float64         `json:"usedHours"`
		}
		results := make([]accNodes, len(accounts))
		var wg sync.WaitGroup
		for i, a := range accounts {
			wg.Add(1)
			go func(idx int, acc GitHubAccount) {
				defer wg.Done()
				list, _ := s.gh.ListCodespaces(acc.Token)
				for j := range list {
					list[j].HasSavedUUID = s.store.GetCodespaceUUID(list[j].Name) != ""
				}
				used := s.store.GetLocalUsage(acc.ID)
				if apiHrs, ok := s.gh.FetchMonthlyUsage(acc.Token, acc.Username); ok {
					s.store.SetLocalUsage(acc.ID, apiHrs)
					used = apiHrs
				}
				results[idx] = accNodes{
					Account: PublicAccount{
						ID:       acc.ID,
						Label:    acc.Label,
						Username: acc.Username,
						HasToken: true,
					},
					Codespaces: list,
					UsedHours:  used,
				}
			}(i, a)
		}
		wg.Wait()
		writeJSON(w, 200, map[string]any{"items": results})
	})

	mux.HandleFunc("/api/codespaces/select", func(w http.ResponseWriter, r *http.Request) {
		var req struct {
			CodespaceName string `json:"codespaceName"`
		}
		if err := readJSON(r, &req); err != nil {
			writeErr(w, 400, "درخواست نامعتبر است")
			return
		}
		acc := s.store.GetActiveAccount()
		if acc == nil {
			writeErr(w, 400, "حسابی انتخاب نشده است")
			return
		}
		s.store.SetSelectedCodespace(acc.ID, req.CodespaceName)
		writeJSON(w, 200, map[string]any{"selectedCodespace": req.CodespaceName})
	})

	mux.HandleFunc("/api/codespaces/power", func(w http.ResponseWriter, r *http.Request) {
		var req struct {
			Name   string `json:"name"`
			Action string `json:"action"` // "start" | "stop" | "delete"
		}
		if err := readJSON(r, &req); err != nil {
			writeErr(w, 400, "درخواست نامعتبر است")
			return
		}
		acc := s.store.GetActiveAccount()
		if acc == nil {
			writeErr(w, 400, "حسابی انتخاب نشده است")
			return
		}
		var err error
		switch req.Action {
		case "start":
			err = s.gh.StartCodespace(acc.Token, req.Name)
		case "stop":
			err = s.gh.StopCodespace(acc.Token, req.Name)
		case "delete":
			err = s.gh.DeleteCodespace(acc.Token, req.Name)
			if err == nil && s.store.GetSelectedCodespace(acc.ID) == req.Name {
				s.store.SetSelectedCodespace(acc.ID, "")
			}
		default:
			writeErr(w, 400, "عملیات نامعتبر است")
			return
		}
		if err != nil {
			writeErr(w, 502, err.Error())
			return
		}
		writeJSON(w, 200, map[string]any{"ok": true})
	})

	mux.HandleFunc("/api/codespaces/check-port", func(w http.ResponseWriter, r *http.Request) {
		name := r.URL.Query().Get("name")
		if name == "" {
			writeErr(w, 400, "نام سرور الزامی است")
			return
		}
		writeJSON(w, 200, s.gh.CheckPort8080(name))
	})

	mux.HandleFunc("/api/codespaces/uuid", func(w http.ResponseWriter, r *http.Request) {
		switch r.Method {
		case "GET":
			name := r.URL.Query().Get("name")
			writeJSON(w, 200, map[string]any{"uuid": s.store.GetCodespaceUUID(name)})
		case "POST":
			var req struct {
				Name         string `json:"name"`
				UUID         string `json:"uuid"`
				FetchFromGit bool   `json:"fetchFromGit"`
				RepoFullName string `json:"repoFullName"`
			}
			if err := readJSON(r, &req); err != nil {
				writeErr(w, 400, "درخواست نامعتبر است")
				return
			}
			if req.FetchFromGit {
				acc := s.store.GetActiveAccount()
				if acc == nil {
					writeErr(w, 400, "حسابی انتخاب نشده است")
					return
				}
				meta := s.gh.FetchRepoXrayMeta(acc.Token, req.RepoFullName)
				if meta.UUID == "" {
					writeErr(w, 404, "شناسه UUID در مخزن یافت نشد")
					return
				}
				s.store.SetCodespaceUUID(req.Name, meta.UUID)
				writeJSON(w, 200, map[string]any{"uuid": meta.UUID})
				return
			}
			s.store.SetCodespaceUUID(req.Name, req.UUID)
			writeJSON(w, 200, map[string]any{"uuid": strings.TrimSpace(req.UUID)})
		default:
			writeErr(w, 405, "Method not allowed")
		}
	})

	mux.HandleFunc("/api/provision", func(w http.ResponseWriter, r *http.Request) {
		if r.Method != "POST" {
			writeErr(w, 405, "Method not allowed")
			return
		}
		var req struct {
			RepoName    string `json:"repoName"`
			Geo         string `json:"geo"`
			IdleMinutes int    `json:"idleMinutes"`
		}
		if err := readJSON(r, &req); err != nil {
			writeErr(w, 400, "درخواست نامعتبر است")
			return
		}
		acc := s.store.GetActiveAccount()
		if acc == nil {
			writeErr(w, 400, "ابتدا یک حساب گیت‌هاب اضافه کنید")
			return
		}
		repo := strings.TrimSpace(req.RepoName)
		if repo == "" {
			repo = "g2ray-private"
		}
		cs, uuid, err := s.gh.ProvisionPrivateCodespace(acc.Token, acc.Username, repo, req.Geo, req.IdleMinutes)
		if err != nil {
			writeErr(w, 502, err.Error())
			return
		}
		s.store.SetCodespaceUUID(cs.Name, uuid)
		s.store.SetSelectedCodespace(acc.ID, cs.Name)
		cs.HasSavedUUID = true
		writeJSON(w, 200, map[string]any{"codespace": cs})
	})

	mux.HandleFunc("/api/region", func(w http.ResponseWriter, r *http.Request) {
		if r.Method != "POST" {
			writeErr(w, 405, "Method not allowed")
			return
		}
		var req struct {
			Geo          string `json:"geo"`
			RepoFullName string `json:"repoFullName"`
		}
		if err := readJSON(r, &req); err != nil {
			writeErr(w, 400, "درخواست نامعتبر است")
			return
		}
		acc := s.store.GetActiveAccount()
		if acc == nil {
			writeErr(w, 400, "حسابی انتخاب نشده است")
			return
		}
		cs, err := s.gh.CreateCodespaceInExistingRepo(acc.Token, req.RepoFullName, req.Geo, 30)
		if err != nil {
			writeErr(w, 502, err.Error())
			return
		}
		meta := s.gh.FetchRepoXrayMeta(acc.Token, req.RepoFullName)
		if meta.UUID != "" {
			s.store.SetCodespaceUUID(cs.Name, meta.UUID)
			cs.HasSavedUUID = true
		}
		s.store.SetSelectedCodespace(acc.ID, cs.Name)
		writeJSON(w, 200, map[string]any{"codespace": cs})
	})

	// Connect / Disconnect / Stop / Ping / IP
	mux.HandleFunc("/api/connect", func(w http.ResponseWriter, r *http.Request) {
		if r.Method != "POST" {
			writeErr(w, 405, "Method not allowed")
			return
		}
		var req struct {
			CodespaceName string `json:"codespaceName"`
		}
		_ = readJSON(r, &req)

		settings := s.store.GetSettings()
		acc := s.store.GetActiveAccount()
		if acc == nil {
			writeErr(w, 400, "ابتدا یک حساب گیت‌هاب اضافه کنید")
			return
		}

		// Explicit codespace requested
		if strings.TrimSpace(req.CodespaceName) != "" {
			list, err := s.gh.ListCodespaces(acc.Token)
			if err != nil {
				writeErr(w, 502, err.Error())
				return
			}
			for _, cs := range list {
				if cs.Name == req.CodespaceName {
					s.store.SetSelectedCodespace(acc.ID, cs.Name)
					s.xray.ConnectNodes([]NodeInput{{
						Token:         acc.Token,
						CodespaceName: cs.Name,
						RepoFullName:  cs.RepoFullName,
						Domain:        cs.Domain,
						KnownUUID:     s.store.GetCodespaceUUID(cs.Name),
					}})
					writeJSON(w, 200, map[string]any{"ok": true})
					return
				}
			}
			writeErr(w, 404, "سرور انتخاب‌شده یافت نشد")
			return
		}

		switch settings.BalancerMode {
		case BalancerSmartQuota:
			accounts := s.store.GetAccounts()
			var bestNode *NodeInput
			var bestAccID string
			bestUsage := 1e12
			for _, a := range accounts {
				list, err := s.gh.ListCodespaces(a.Token)
				if err != nil || len(list) == 0 {
					continue
				}
				used := s.store.GetLocalUsage(a.ID)
				if apiHrs, ok := s.gh.FetchMonthlyUsage(a.Token, a.Username); ok {
					s.store.SetLocalUsage(a.ID, apiHrs)
					used = apiHrs
				}
				if used < bestUsage {
					pref := s.store.GetSelectedCodespace(a.ID)
					chosen := list[0]
					for _, cs := range list {
						if cs.Name == pref {
							chosen = cs
							break
						}
					}
					bestUsage = used
					bestAccID = a.ID
					n := NodeInput{
						Token:         a.Token,
						CodespaceName: chosen.Name,
						RepoFullName:  chosen.RepoFullName,
						Domain:        chosen.Domain,
						KnownUUID:     s.store.GetCodespaceUUID(chosen.Name),
					}
					bestNode = &n
				}
			}
			if bestNode == nil {
				writeErr(w, 404, "هیچ سروری در حساب‌های شما یافت نشد؛ ابتدا یک سرور ایجاد کنید")
				return
			}
			s.store.SetActiveAccountID(bestAccID)
			s.store.SetSelectedCodespace(bestAccID, bestNode.CodespaceName)
			s.xray.ConnectNodes([]NodeInput{*bestNode})
			writeJSON(w, 200, map[string]any{"ok": true})

		case BalancerMultiXray:
			selSet := map[string]bool{}
			for _, k := range settings.BalancerSelectedKeys {
				selSet[k] = true
			}
			var nodes []NodeInput
			for _, a := range s.store.GetAccounts() {
				list, err := s.gh.ListCodespaces(a.Token)
				if err != nil {
					continue
				}
				for _, cs := range list {
					if selSet[a.ID+"::"+cs.Name] {
						nodes = append(nodes, NodeInput{
							Token:         a.Token,
							CodespaceName: cs.Name,
							RepoFullName:  cs.RepoFullName,
							Domain:        cs.Domain,
							KnownUUID:     s.store.GetCodespaceUUID(cs.Name),
						})
					}
				}
			}
			if len(nodes) == 0 {
				writeErr(w, 400, "در بخش بالانسر حداقل یک سرور را انتخاب کنید")
				return
			}
			s.xray.ConnectNodes(nodes)
			writeJSON(w, 200, map[string]any{"ok": true})

		default:
			list, err := s.gh.ListCodespaces(acc.Token)
			if err != nil {
				writeErr(w, 502, err.Error())
				return
			}
			if len(list) == 0 {
				writeErr(w, 404, "NO_CODESPACE")
				return
			}
			pref := s.store.GetSelectedCodespace(acc.ID)
			chosen := list[0]
			for _, cs := range list {
				if cs.Name == pref {
					chosen = cs
					break
				}
			}
			s.store.SetSelectedCodespace(acc.ID, chosen.Name)
			s.xray.ConnectNodes([]NodeInput{{
				Token:         acc.Token,
				CodespaceName: chosen.Name,
				RepoFullName:  chosen.RepoFullName,
				Domain:        chosen.Domain,
				KnownUUID:     s.store.GetCodespaceUUID(chosen.Name),
			}})
			writeJSON(w, 200, map[string]any{"ok": true})
		}
	})

	mux.HandleFunc("/api/disconnect", func(w http.ResponseWriter, r *http.Request) {
		s.xray.Disconnect()
		writeJSON(w, 200, map[string]any{"ok": true, "vpn": s.xray.GetState()})
	})

	mux.HandleFunc("/api/stop-now", func(w http.ResponseWriter, r *http.Request) {
		go s.xray.StopServerNow()
		writeJSON(w, 200, map[string]any{"ok": true})
	})

	mux.HandleFunc("/api/ping", func(w http.ResponseWriter, r *http.Request) {
		ms, err := s.xray.MeasurePing()
		if err != nil {
			writeErr(w, 502, "پینگ برقرار نشد: "+err.Error())
			return
		}
		writeJSON(w, 200, map[string]any{"pingMs": ms})
	})

	mux.HandleFunc("/api/ip", func(w http.ResponseWriter, r *http.Request) {
		st := s.xray.GetState()
		// In TUN mode, fetch directly (no local HTTP proxy) so the displayed IP proves
		// real Windows system-wide traffic is actually exiting through the TUN tunnel.
		viaProxy := st.Status == StatusConnected && !st.TunActive
		info := s.gh.FetchPublicIP(viaProxy, HTTPPort)
		if info == nil {
			writeJSON(w, 200, map[string]any{"ip": nil})
			return
		}
		writeJSON(w, 200, map[string]any{"ip": info})
	})

	// Relays
	mux.HandleFunc("/api/relays", func(w http.ResponseWriter, r *http.Request) {
		switch r.Method {
		case "GET":
			writeJSON(w, 200, map[string]any{
				"relays":        s.store.GetRelays(),
				"activeRelayId": s.store.GetActiveRelayID(),
				"relayEnabled":  s.store.GetSettings().RelayEnabled,
			})
		case "POST":
			var req struct {
				Text   string `json:"text"`
				SubURL string `json:"subUrl"`
			}
			if err := readJSON(r, &req); err != nil {
				writeErr(w, 400, "درخواست نامعتبر است")
				return
			}
			raw := req.Text
			if strings.TrimSpace(req.SubURL) != "" {
				body, err := s.gh.FetchTextURL(req.SubURL)
				if err != nil {
					writeErr(w, 502, err.Error())
					return
				}
				raw = body
			}
			links := ExtractVlessLinks(raw)
			if len(links) == 0 {
				writeErr(w, 400, "هیچ نشانی vless:// معتبری یافت نشد")
				return
			}
			var parsed []RelayProfile
			for _, l := range links {
				if p, err := ParseVlessMetadata(l); err == nil {
					parsed = append(parsed, p)
				}
			}
			if len(parsed) == 0 {
				writeErr(w, 400, "ساختار لینک‌های یافت‌شده معتبر نبود")
				return
			}
			all := s.store.AddRelays(parsed)
			writeJSON(w, 200, map[string]any{
				"added":         len(parsed),
				"relays":        all,
				"activeRelayId": s.store.GetActiveRelayID(),
				"relayEnabled":  s.store.GetSettings().RelayEnabled,
			})
		case "DELETE":
			id := r.URL.Query().Get("id")
			all := s.store.RemoveRelay(id)
			writeJSON(w, 200, map[string]any{
				"relays":        all,
				"activeRelayId": s.store.GetActiveRelayID(),
				"relayEnabled":  s.store.GetSettings().RelayEnabled,
			})
		default:
			writeErr(w, 405, "Method not allowed")
		}
	})

	mux.HandleFunc("/api/relays/active", func(w http.ResponseWriter, r *http.Request) {
		var req struct {
			RelayID string `json:"relayId"`
			Enabled *bool  `json:"enabled"`
		}
		if err := readJSON(r, &req); err != nil {
			writeErr(w, 400, "درخواست نامعتبر است")
			return
		}
		if req.RelayID != "" {
			s.store.SetActiveRelayID(req.RelayID)
		}
		if req.Enabled != nil {
			en := *req.Enabled
			s.store.UpdateSettings(func(cfg *PersistedConfig) {
				cfg.RelayEnabled = en
			})
		}
		writeJSON(w, 200, map[string]any{
			"activeRelayId": s.store.GetActiveRelayID(),
			"relayEnabled":  s.store.GetSettings().RelayEnabled,
		})
	})

	// Settings
	mux.HandleFunc("/api/settings", func(w http.ResponseWriter, r *http.Request) {
		if r.Method == "GET" {
			writeJSON(w, 200, s.store.GetSettings())
			return
		}
		var req struct {
			RelayEnabled         *bool         `json:"relayEnabled"`
			AutoStopOnDisconnect *bool         `json:"autoStopOnDisconnect"`
			GraceStopMinutes     *int          `json:"graceStopMinutes"`
			BalancerMode         *BalancerMode `json:"balancerMode"`
			BalancerSelectedKeys []string      `json:"balancerSelectedKeys"`
			XhttpMode            *string       `json:"xhttpMode"`
			AllowLan             *bool         `json:"allowLan"`
			SystemProxyEnabled   *bool         `json:"systemProxyEnabled"`
			TunMode              *bool         `json:"tunMode"`
		}
		if err := readJSON(r, &req); err != nil {
			writeErr(w, 400, "درخواست نامعتبر است")
			return
		}
		updated := s.store.UpdateSettings(func(cfg *PersistedConfig) {
			if req.RelayEnabled != nil {
				cfg.RelayEnabled = *req.RelayEnabled
			}
			if req.AutoStopOnDisconnect != nil {
				cfg.AutoStopOnDisconnect = *req.AutoStopOnDisconnect
			}
			if req.GraceStopMinutes != nil {
				cfg.GraceStopMinutes = *req.GraceStopMinutes
			}
			if req.BalancerMode != nil {
				cfg.BalancerMode = *req.BalancerMode
			}
			if req.BalancerSelectedKeys != nil {
				cfg.BalancerSelectedKeys = req.BalancerSelectedKeys
			}
			if req.XhttpMode != nil {
				cfg.XhttpMode = *req.XhttpMode
			}
			if req.AllowLan != nil {
				cfg.AllowLan = *req.AllowLan
			}
			if req.SystemProxyEnabled != nil {
				cfg.SystemProxyEnabled = *req.SystemProxyEnabled
			}
			if req.TunMode != nil {
				cfg.TunMode = *req.TunMode
			}
		})
		writeJSON(w, 200, updated)
	})

	// Open external URL in system browser
	mux.HandleFunc("/api/open-url", func(w http.ResponseWriter, r *http.Request) {
		var req struct {
			URL string `json:"url"`
		}
		if err := readJSON(r, &req); err != nil {
			writeErr(w, 400, "درخواست نامعتبر است")
			return
		}
		if strings.HasPrefix(req.URL, "https://") || strings.HasPrefix(req.URL, "http://") {
			cmd := exec.Command("rundll32", "url.dll,FileProtocolHandler", req.URL)
			cmd.SysProcAttr = &syscall.SysProcAttr{HideWindow: true}
			_ = cmd.Start()
		}
		writeJSON(w, 200, map[string]any{"ok": true})
	})

	// Relaunch elevated as Administrator (required for Windows TUN mode)
	mux.HandleFunc("/api/relaunch-admin", func(w http.ResponseWriter, r *http.Request) {
		if r.Method != "POST" {
			writeErr(w, 405, "Method not allowed")
			return
		}
		var req struct {
			EnableTun bool `json:"enableTun"`
		}
		_ = readJSON(r, &req)
		if req.EnableTun {
			s.store.UpdateSettings(func(cfg *PersistedConfig) {
				cfg.TunMode = true
			})
		}
		if err := RelaunchAsAdmin(); err != nil {
			writeErr(w, 500, err.Error())
			return
		}
		writeJSON(w, 200, map[string]any{"ok": true})
		go func() {
			time.Sleep(250 * time.Millisecond)
			s.triggerShutdown()
		}()
	})

	// Open LAN ports in Windows Firewall via UAC prompt
	mux.HandleFunc("/api/allow-lan-firewall", func(w http.ResponseWriter, r *http.Request) {
		if r.Method != "POST" {
			writeErr(w, 405, "Method not allowed")
			return
		}
		if err := AllowLanFirewallRules(); err != nil {
			writeErr(w, 500, err.Error())
			return
		}
		writeJSON(w, 200, map[string]any{"ok": true})
	})

	// Clean exit
	mux.HandleFunc("/api/shutdown", func(w http.ResponseWriter, r *http.Request) {
		writeJSON(w, 200, map[string]any{"ok": true})
		go func() {
			time.Sleep(150 * time.Millisecond)
			s.triggerShutdown()
		}()
	})

	return mux
}

func openDefaultBrowser(appURL string) {
	cmd := exec.Command("rundll32", "url.dll,FileProtocolHandler", appURL)
	cmd.SysProcAttr = &syscall.SysProcAttr{HideWindow: true}
	_ = cmd.Start()
}

func main() {
	runtime.LockOSThread()

	// Never inherit external proxy env vars (e.g. HTTP_PROXY=127.0.0.1:2080 from other apps)
	// so Go, xray.exe, and WebView2 always connect directly without depending on port 2080.
	for _, k := range []string{"HTTP_PROXY", "HTTPS_PROXY", "ALL_PROXY", "http_proxy", "https_proxy", "all_proxy"} {
		_ = os.Unsetenv(k)
	}

	noBrowser := flag.Bool("no-browser", false, "Run headless without launching the native window")
	portFlag := flag.Int("port", 17890, "Preferred local UI port")
	flag.Parse()

	store, err := NewStore()
	if err != nil {
		fmt.Fprintf(os.Stderr, "store init error: %v\n", err)
		os.Exit(1)
	}
	gh := NewGitHubClient()
	sysProxy := NewSysProxyManager()
	xray := NewXrayManager(store, gh, sysProxy)

	addr := fmt.Sprintf("127.0.0.1:%d", *portFlag)
	ln, err := net.Listen("tcp", addr)
	if err != nil {
		ln, err = net.Listen("tcp", "127.0.0.1:0")
		if err != nil {
			fmt.Fprintf(os.Stderr, "listen error: %v\n", err)
			os.Exit(1)
		}
	}
	appURL := "http://" + ln.Addr().String()

	srv := &Server{
		store:      store,
		gh:         gh,
		sysProxy:   sysProxy,
		xray:       xray,
		shutdownCh: make(chan struct{}),
	}
	srv.httpServer = &http.Server{Handler: srv.routes()}

	go func() {
		_ = srv.httpServer.Serve(ln)
	}()

	sigCh := make(chan os.Signal, 1)
	signal.Notify(sigCh, os.Interrupt, syscall.SIGTERM)

	if *noBrowser {
		fmt.Printf("G2Ray Control UI listening at %s\n", appURL)
		select {
		case <-sigCh:
		case <-srv.shutdownCh:
		}
	} else {
		localAppData := os.Getenv("LOCALAPPDATA")
		dataPath := filepath.Join(localAppData, "G2RayControl", "webview2")
		_ = os.MkdirAll(dataPath, 0o700)

		w := webview2.NewWithOptions(webview2.WebViewOptions{
			Debug:     false,
			AutoFocus: true,
			DataPath:  dataPath,
			WindowOptions: webview2.WindowOptions{
				Title:  "G2Ray Control",
				Width:  460,
				Height: 840,
				Center: true,
			},
		})
		if w != nil {
			defer w.Destroy()
			go func() {
				select {
				case <-sigCh:
					w.Dispatch(func() { w.Terminate() })
				case <-srv.shutdownCh:
					w.Dispatch(func() { w.Terminate() })
				}
			}()
			w.Navigate(appURL)
			w.Run()
		} else {
			// Rare fallback if WebView2 fails: open default browser and keep backend alive
			openDefaultBrowser(appURL)
			select {
			case <-sigCh:
			case <-srv.shutdownCh:
			}
		}
	}

	xray.Shutdown()
	ctx, cancel := context.WithTimeout(context.Background(), 2*time.Second)
	defer cancel()
	_ = srv.httpServer.Shutdown(ctx)
}
