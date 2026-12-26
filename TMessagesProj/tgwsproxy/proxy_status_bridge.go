package main

import "strings"

// The JNI bridge reads the MTProto runtime directly. Keep one copy of route
// state for adaptive routing, without a second set of SOCKS display counters.
func init() { initRouteRuntimeState() }

func transportForRoute(route routeKind) string {
	if route == routeTCPFallback {
		return "tcp"
	}
	return "websocket"
}

func resetProxyRouteDisplayState() {
	resetRouteRuntimeState()
	resetDestinationModeMetrics()
}

func noteActiveRoute(route routeKind) {
	settings := getRuntimeSettings()
	if !settings.PolicyPresent || isRouteAllowedByPolicy(settings, route) {
		noteActiveRouteRuntime(route)
	}
}

func escapeStatusField(s string) string {
	return strings.ReplaceAll(strings.ReplaceAll(s, ";", ","), "\n", " ")
}
