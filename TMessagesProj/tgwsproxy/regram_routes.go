//go:build android || regram_jni

package main

import "tg-ws-proxy/mtproxyfrontend"

// The embedded client never provisions a VPN. Keep the upstream route identifier
// recognizable so unsupported requests fail instead of enabling a direct route.
const routeAWGWarp routeKind = "awg_warp"
const mtProtoAWGWarpBackend = "awg_warp"

func newMtProtoAWGWarpConnector() mtproxyfrontend.OutboundConnector { return nil }
func exclusiveAWGWarpRouteEnabled() bool                            { return false }
func withAWGWarpRoute(routes []routeKind) []routeKind               { return routes }
