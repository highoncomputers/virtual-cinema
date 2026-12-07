# Network troubleshooting

## First: the diagnostics screen

*Settings → Network diagnostics* shows your local IP, the active network type, whether a
theatre server is configured, and whether it is reachable (TCP connect with a 5 s timeout).

## Same Wi-Fi

- Host and guest must be on the **same** SSID; guest networks on hotels and public Wi-Fi often
  block client-to-client traffic.
- Enter exactly `IP:PORT` from the invitation (e.g. `192.168.1.7:47555`).
- If the guest sees "Could not reach", check that the host's screen is still in the theatre
  (the app stops listening when the cinema activity is closed).
- Some routers isolate wireless clients ("AP isolation"). Turn it off, or use the relay.

## Different networks

- Both people need a relay address in *Settings → Theatre server*.
- If the relay is unreachable, the app says so and retries every 3 s for new joins.
- If the relay answers `ERR full`, the room really has two people in it — that is the two-seat
  rule, not a bug.

## Mobile data

- The relay is outbound TCP; carrier CGNAT does not matter.
- Voice uses ~32 kB/s; a metered connection will notice. Mute when you do not need it.
- Switching Wi-Fi ↔ mobile data drops the TCP socket. The guest side retries; if it still fails,
  leave the room and rejoin. The host keeps the room open while waiting.

## Latency

| Path | Typical extra latency |
|---|---|
| Direct, same Wi-Fi | 2–15 ms |
| Relay in your country | 20–60 ms |
| Relay on another continent | 100–250 ms |
| Voice over relay on another continent | noticeable ~200–400 ms round trip |

Movement at 12 Hz with interpolation hides latency up to ~200 ms well. Film playback is local,
so it never stutters because of the network; only the synchronisation commands travel.

## Signs something is wrong

| On screen | Meaning |
|---|---|
| `SOLO · OFFLINE` | no relay configured and no direct connection |
| `WAITING FOR GUEST` | host is listening, nobody has joined yet |
| `CONNECTING…` | socket is being opened |
| `RECONNECTING…` | connection dropped; retry loop running |
| `ROOM FULL` | third participant — the room is two seats only |
| `CONNECTED · RELAY` / `CONNECTED · DIRECT` | healthy |

## If the cinema is empty

- The guest joined with a different code (codes are case-insensitive, but not typo-tolerant).
- Direct join used the wrong IP (check the invitation again after a Wi-Fi change).

## Ports

| Port | Purpose |
|---|---|
| 47555 | plain relay, or the host's direct listener |
| 47556 | TLS relay (certs mounted in the compose file) |

No UDP is needed anywhere; no port forwarding is needed on the users' phones.
