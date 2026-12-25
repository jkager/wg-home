package e2e

import (
	"fmt"
	"regexp"
	"strconv"
	"strings"
	"testing"
	"time"
)

func TestLatestANR(t *testing.T) {
	const events = "--------- beginning of events\n" +
		"1798110000.100  822  987 I am_anr  : [0,1270,com.android.launcher3,0,earlier]\n" +
		"1798110050.234  822  989 I am_anr  : [0,2314,org.example:worker,0,private reason, more text]"
	if got := latestANR(events); got != "process=org.example:worker pid=2314 at 2026-12-24T11:00:50.234Z" {
		t.Errorf("unexpected summary %q", got)
	}
	for _, log := range []string{"", "permission denied", events + "\ninvalid am_anr event", "1798110050.234  822  989 I am_anr  : [0,23,malformed text,0,reason]"} {
		if got := latestANR(log); got != "unavailable" {
			t.Errorf("expected unavailable, got %q", got)
		}
	}
}

// am_anr includes free-form details after the process name. Never log those.
func latestANR(events string) string {
	lines := strings.Split(strings.TrimSpace(events), "\n")
	line := regexp.MustCompile(`^ *(\d{10})\.(\d{3}) +\d+ +\d+ +I +am_anr *: \[\d+,(\d+),([a-zA-Z0-9._:]+),`)
	last := line.FindStringSubmatch(lines[len(lines)-1])
	if last == nil {
		return "unavailable"
	}
	seconds, _ := strconv.ParseInt(last[1], 10, 64)
	millis, _ := strconv.ParseInt(last[2], 10, 64)
	at := time.Unix(seconds, millis*1e6).UTC()
	return fmt.Sprintf("process=%s pid=%s at %s", last[4], last[3], at.Format(time.RFC3339Nano))
}
