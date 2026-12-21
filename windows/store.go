package main

import (
	"crypto/rand"
	"encoding/hex"
	"encoding/json"
	"fmt"
	"os"
	"path/filepath"
	"strings"
	"sync"
	"time"
)

type PersistedConfig struct {
	Accounts             []GitHubAccount    `json:"accounts"`
	ActiveAccountID      string             `json:"activeAccountId"`
	SelectedCodespaces   map[string]string  `json:"selectedCodespaces"`
	CodespaceUUIDs       map[string]string  `json:"codespaceUuids"`
	LocalUsage           map[string]float64 `json:"localUsage"` // key: accountId_YYYY-MM
	Relays               []RelayProfile     `json:"relays"`
	ActiveRelayID        string             `json:"activeRelayId"`
	RelayEnabled         bool               `json:"relayEnabled"`
	AutoStopOnDisconnect bool               `json:"autoStopOnDisconnect"`
	GraceStopMinutes     int                `json:"graceStopMinutes"`
	BalancerMode         BalancerMode       `json:"balancerMode"`
	BalancerSelectedKeys []string           `json:"balancerSelectedKeys"`
	XhttpMode            string             `json:"xhttpMode"`
	AllowLan             bool               `json:"allowLan"`
	SystemProxyEnabled   bool               `json:"systemProxyEnabled"`
	TunMode              bool               `json:"tunMode"`
}

type Store struct {
	mu   sync.RWMutex
	path string
	cfg  PersistedConfig
}

func NewStore() (*Store, error) {
	appData := os.Getenv("APPDATA")
	if appData == "" {
		home, err := os.UserHomeDir()
		if err != nil {
			return nil, err
		}
		appData = filepath.Join(home, "AppData", "Roaming")
	}
	dir := filepath.Join(appData, "G2RayControl")
	if err := os.MkdirAll(dir, 0o700); err != nil {
		return nil, err
	}
	s := &Store{
		path: filepath.Join(dir, "config.json"),
		cfg: PersistedConfig{
			Accounts:             []GitHubAccount{},
			SelectedCodespaces:   map[string]string{},
			CodespaceUUIDs:       map[string]string{},
			LocalUsage:           map[string]float64{},
			Relays:               []RelayProfile{},
			AutoStopOnDisconnect: true,
			GraceStopMinutes:     5,
			BalancerMode:         BalancerSingle,
			BalancerSelectedKeys: []string{},
			XhttpMode:            "auto",
			AllowLan:             true,
			SystemProxyEnabled:   true,
		},
	}
	_ = s.load()
	return s, nil
}

func (s *Store) load() error {
	data, err := os.ReadFile(s.path)
	if err != nil {
		return err
	}
	var loaded PersistedConfig
	if err := json.Unmarshal(data, &loaded); err != nil {
		return err
	}
	if loaded.Accounts == nil {
		loaded.Accounts = []GitHubAccount{}
	}
	if loaded.SelectedCodespaces == nil {
		loaded.SelectedCodespaces = map[string]string{}
	}
	if loaded.CodespaceUUIDs == nil {
		loaded.CodespaceUUIDs = map[string]string{}
	}
	if loaded.LocalUsage == nil {
		loaded.LocalUsage = map[string]float64{}
	}
	if loaded.Relays == nil {
		loaded.Relays = []RelayProfile{}
	}
	if loaded.BalancerSelectedKeys == nil {
		loaded.BalancerSelectedKeys = []string{}
	}
	if loaded.GraceStopMinutes < 1 || loaded.GraceStopMinutes > 120 {
		loaded.GraceStopMinutes = 5
	}
	if loaded.BalancerMode == "" {
		loaded.BalancerMode = BalancerSingle
	}
	if loaded.XhttpMode == "" {
		loaded.XhttpMode = "auto"
	}
	s.cfg = loaded
	return nil
}

func (s *Store) saveLocked() error {
	data, err := json.MarshalIndent(s.cfg, "", "  ")
	if err != nil {
		return err
	}
	tmp := s.path + ".tmp"
	if err := os.WriteFile(tmp, data, 0o600); err != nil {
		return err
	}
	return os.Rename(tmp, s.path)
}

func newID() string {
	b := make([]byte, 12)
	_, _ = rand.Read(b)
	return hex.EncodeToString(b)
}

func usageKey(accountID string) string {
	return fmt.Sprintf("%s_%s", accountID, time.Now().Format("2006-01"))
}

func (s *Store) GetAccounts() []GitHubAccount {
	s.mu.RLock()
	defer s.mu.RUnlock()
	out := make([]GitHubAccount, len(s.cfg.Accounts))
	copy(out, s.cfg.Accounts)
	return out
}

func (s *Store) GetPublicAccounts() []PublicAccount {
	s.mu.RLock()
	defer s.mu.RUnlock()
	out := make([]PublicAccount, len(s.cfg.Accounts))
	for i, a := range s.cfg.Accounts {
		out[i] = PublicAccount{
			ID:       a.ID,
			Label:    a.Label,
			Username: a.Username,
			HasToken: strings.TrimSpace(a.Token) != "",
		}
	}
	return out
}

func (s *Store) GetActiveAccount() *GitHubAccount {
	s.mu.RLock()
	defer s.mu.RUnlock()
	for _, a := range s.cfg.Accounts {
		if a.ID == s.cfg.ActiveAccountID {
			cp := a
			return &cp
		}
	}
	if len(s.cfg.Accounts) > 0 {
		cp := s.cfg.Accounts[0]
		return &cp
	}
	return nil
}

func (s *Store) GetActiveAccountID() string {
	s.mu.RLock()
	defer s.mu.RUnlock()
	for _, a := range s.cfg.Accounts {
		if a.ID == s.cfg.ActiveAccountID {
			return a.ID
		}
	}
	if len(s.cfg.Accounts) > 0 {
		return s.cfg.Accounts[0].ID
	}
	return ""
}

func (s *Store) SaveAccount(label, username, token string) GitHubAccount {
	s.mu.Lock()
	defer s.mu.Unlock()
	cleanUser := strings.TrimSpace(username)
	cleanLabel := strings.TrimSpace(label)
	cleanToken := strings.TrimSpace(token)
	for i, a := range s.cfg.Accounts {
		if strings.EqualFold(a.Username, cleanUser) {
			updated := GitHubAccount{
				ID:       a.ID,
				Label:    cleanLabel,
				Username: cleanUser,
				Token:    cleanToken,
			}
			s.cfg.Accounts[i] = updated
			s.cfg.ActiveAccountID = updated.ID
			_ = s.saveLocked()
			return updated
		}
	}
	acc := GitHubAccount{
		ID:       newID(),
		Label:    cleanLabel,
		Username: cleanUser,
		Token:    cleanToken,
	}
	s.cfg.Accounts = append(s.cfg.Accounts, acc)
	s.cfg.ActiveAccountID = acc.ID
	_ = s.saveLocked()
	return acc
}

func (s *Store) RemoveAccount(id string) {
	s.mu.Lock()
	defer s.mu.Unlock()
	next := make([]GitHubAccount, 0, len(s.cfg.Accounts))
	for _, a := range s.cfg.Accounts {
		if a.ID != id {
			next = append(next, a)
		}
	}
	s.cfg.Accounts = next
	if s.cfg.ActiveAccountID == id {
		if len(next) > 0 {
			s.cfg.ActiveAccountID = next[0].ID
		} else {
			s.cfg.ActiveAccountID = ""
		}
	}
	_ = s.saveLocked()
}

func (s *Store) SetActiveAccountID(id string) {
	s.mu.Lock()
	defer s.mu.Unlock()
	s.cfg.ActiveAccountID = id
	_ = s.saveLocked()
}

func (s *Store) GetSelectedCodespace(accountID string) string {
	s.mu.RLock()
	defer s.mu.RUnlock()
	return s.cfg.SelectedCodespaces[accountID]
}

func (s *Store) SetSelectedCodespace(accountID, name string) {
	s.mu.Lock()
	defer s.mu.Unlock()
	if strings.TrimSpace(name) == "" {
		delete(s.cfg.SelectedCodespaces, accountID)
	} else {
		s.cfg.SelectedCodespaces[accountID] = strings.TrimSpace(name)
	}
	_ = s.saveLocked()
}

func (s *Store) GetCodespaceUUID(name string) string {
	s.mu.RLock()
	defer s.mu.RUnlock()
	return s.cfg.CodespaceUUIDs[name]
}

func (s *Store) SetCodespaceUUID(name, uuid string) {
	s.mu.Lock()
	defer s.mu.Unlock()
	clean := strings.TrimSpace(uuid)
	if clean == "" {
		delete(s.cfg.CodespaceUUIDs, name)
	} else {
		s.cfg.CodespaceUUIDs[name] = clean
	}
	_ = s.saveLocked()
}

func (s *Store) GetLocalUsage(accountID string) float64 {
	s.mu.RLock()
	defer s.mu.RUnlock()
	v := s.cfg.LocalUsage[usageKey(accountID)]
	if v < 0 {
		return 0
	}
	return v
}

func (s *Store) SetLocalUsage(accountID string, hours float64) {
	s.mu.Lock()
	defer s.mu.Unlock()
	if hours < 0 {
		hours = 0
	}
	if hours > 9999 {
		hours = 9999
	}
	s.cfg.LocalUsage[usageKey(accountID)] = hours
	_ = s.saveLocked()
}

func (s *Store) AddLocalUsage(accountID string, delta float64) float64 {
	s.mu.Lock()
	defer s.mu.Unlock()
	k := usageKey(accountID)
	v := s.cfg.LocalUsage[k] + delta
	if v < 0 {
		v = 0
	}
	if v > 9999 {
		v = 9999
	}
	s.cfg.LocalUsage[k] = v
	_ = s.saveLocked()
	return v
}

func (s *Store) GetRelays() []RelayProfile {
	s.mu.RLock()
	defer s.mu.RUnlock()
	out := make([]RelayProfile, len(s.cfg.Relays))
	copy(out, s.cfg.Relays)
	return out
}

func (s *Store) GetActiveRelayID() string {
	s.mu.RLock()
	defer s.mu.RUnlock()
	return s.cfg.ActiveRelayID
}

func (s *Store) GetActiveRelayURI() string {
	s.mu.RLock()
	defer s.mu.RUnlock()
	for _, r := range s.cfg.Relays {
		if r.ID == s.cfg.ActiveRelayID {
			return r.URI
		}
	}
	if len(s.cfg.Relays) > 0 {
		return s.cfg.Relays[0].URI
	}
	return ""
}

func (s *Store) AddRelays(incoming []RelayProfile) []RelayProfile {
	s.mu.Lock()
	defer s.mu.Unlock()
	for _, inc := range incoming {
		found := false
		for i, ex := range s.cfg.Relays {
			if ex.URI == inc.URI {
				inc.ID = ex.ID
				s.cfg.Relays[i] = inc
				found = true
				break
			}
		}
		if !found {
			if inc.ID == "" {
				inc.ID = newID()
			}
			s.cfg.Relays = append(s.cfg.Relays, inc)
		}
	}
	if s.cfg.ActiveRelayID == "" && len(s.cfg.Relays) > 0 {
		s.cfg.ActiveRelayID = s.cfg.Relays[0].ID
	}
	if len(s.cfg.Relays) > 0 {
		s.cfg.RelayEnabled = true
	}
	_ = s.saveLocked()
	out := make([]RelayProfile, len(s.cfg.Relays))
	copy(out, s.cfg.Relays)
	return out
}

func (s *Store) SetActiveRelayID(id string) {
	s.mu.Lock()
	defer s.mu.Unlock()
	s.cfg.ActiveRelayID = id
	s.cfg.RelayEnabled = id != ""
	_ = s.saveLocked()
}

func (s *Store) RemoveRelay(id string) []RelayProfile {
	s.mu.Lock()
	defer s.mu.Unlock()
	next := make([]RelayProfile, 0, len(s.cfg.Relays))
	for _, r := range s.cfg.Relays {
		if r.ID != id {
			next = append(next, r)
		}
	}
	s.cfg.Relays = next
	if s.cfg.ActiveRelayID == id {
		if len(next) > 0 {
			s.cfg.ActiveRelayID = next[0].ID
		} else {
			s.cfg.ActiveRelayID = ""
			s.cfg.RelayEnabled = false
		}
	}
	_ = s.saveLocked()
	return next
}

func (s *Store) GetSettings() AppSettings {
	s.mu.RLock()
	defer s.mu.RUnlock()
	keys := make([]string, len(s.cfg.BalancerSelectedKeys))
	copy(keys, s.cfg.BalancerSelectedKeys)
	return AppSettings{
		RelayEnabled:         s.cfg.RelayEnabled,
		AutoStopOnDisconnect: s.cfg.AutoStopOnDisconnect,
		GraceStopMinutes:     s.cfg.GraceStopMinutes,
		BalancerMode:         s.cfg.BalancerMode,
		BalancerSelectedKeys: keys,
		XhttpMode:            s.cfg.XhttpMode,
		AllowLan:             s.cfg.AllowLan,
		SystemProxyEnabled:   s.cfg.SystemProxyEnabled,
		TunMode:              s.cfg.TunMode,
	}
}

func (s *Store) UpdateSettings(fn func(cfg *PersistedConfig)) AppSettings {
	s.mu.Lock()
	defer s.mu.Unlock()
	fn(&s.cfg)
	if s.cfg.GraceStopMinutes < 1 {
		s.cfg.GraceStopMinutes = 1
	}
	if s.cfg.GraceStopMinutes > 120 {
		s.cfg.GraceStopMinutes = 120
	}
	if s.cfg.XhttpMode == "" {
		s.cfg.XhttpMode = "auto"
	}
	if s.cfg.BalancerMode == "" {
		s.cfg.BalancerMode = BalancerSingle
	}
	_ = s.saveLocked()
	keys := make([]string, len(s.cfg.BalancerSelectedKeys))
	copy(keys, s.cfg.BalancerSelectedKeys)
	return AppSettings{
		RelayEnabled:         s.cfg.RelayEnabled,
		AutoStopOnDisconnect: s.cfg.AutoStopOnDisconnect,
		GraceStopMinutes:     s.cfg.GraceStopMinutes,
		BalancerMode:         s.cfg.BalancerMode,
		BalancerSelectedKeys: keys,
		XhttpMode:            s.cfg.XhttpMode,
		AllowLan:             s.cfg.AllowLan,
		SystemProxyEnabled:   s.cfg.SystemProxyEnabled,
		TunMode:              s.cfg.TunMode,
	}
}
