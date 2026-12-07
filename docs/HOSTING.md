# Hosting the theatre relay

The app needs a small TCP relay so two people on different networks can share a room. It is one
Java file with no dependencies.

## Option 0 — no server at all (same Wi-Fi)

Host taps *HOST A THEATER*, the invitation shows `192.168.x.y:47555`. The guest enters exactly
that in *JOIN A THEATER*. Nothing to deploy. This does not work across different networks.

## Option 1 — Oracle Cloud Always Free (recommended free path)

Oracle's Always Free tier includes Arm Ampere A1 instances (up to 4 OCPU / 24 GB) and an
`Always Free`-eligible micro instance. Free-tier availability varies by region and Oracle can
change the offer; this is not a promise of permanent free hosting.

1. Create an Ubuntu 22.04 or 24.04 instance (Ampere A1 fits the free allowance).
2. Open the port in the VCN security list: ingress TCP **47555** (and **47556** if you add TLS).
3. Install Docker, clone this repository, then:

   ```bash
   cd virtual-cinema
   docker compose -f backend/docker/docker-compose.yml up -d --build
   ```

4. In the app: *Settings → Theatre server* → `relay://YOUR.IP.OR.DOMAIN:47555`.
5. Host and guest both tap through; the invitation code now works from anywhere.

Without a domain, plain `relay://` (unencrypted TCP) is used. Room codes are not secrets in the
cryptographic sense: they identify a room, they do not protect the content. Use TLS if you care
about the link.

## Option 2 — any small VPS

Hetzner, DigitalOcean, Fly.io, a Raspberry Pi with a public IP, an old laptop with a tunnel — any
of them work. Rough resource use: ~1 MB of RAM per room, negligible CPU. 20 rooms is a few MB.

## Option 3 — TLS in front (recommended when using a domain)

`docker-compose.yml` has a `tls` profile that terminates TLS on 47556 with a certificate you
mount at `backend/docker/certs/fullchain.pem` and `privkey.pem` (Let's Encrypt or any CA). Then
use `tls://your.domain:47556` in the app. The client validates the certificate against Android's
system trust store — no pinning hacks, no "trust all" flag.

```bash
docker compose -f backend/docker/docker-compose.yml --profile tls up -d --build
```

## Bandwidth and limits

| Traffic | Rate | Notes |
|---|---|---|
| Room state | ~1 kB/s per person | 12 Hz, JSON |
| Voice | ~32 kB/s per direction | 16 kHz mono, 20 ms frames, no codec |
| Film | **0** through the relay | media is played locally from the same URL |

A two-hour film session with voice both ways is roughly 32 + 32 kB/s × 7200 s ≈ 460 MB. If that
is too much, mute the microphone; state alone is a few MB per hour.

## Running without Docker

```bash
javac -d out backend/relay/RelayServer.java
java -cp out RelayServer 47555
```

Use a process supervisor (`systemd`, `runit`, `tmux`) to keep it alive. A `systemd` unit:

```ini
[Unit]
Description=Virtual Cinema relay
After=network-online.target

[Service]
ExecStart=/usr/bin/java -cp /opt/virtual-cinema/relay RelayServer 47555
Restart=always
User=relay

[Install]
WantedBy=multi-user.target
```

## Security notes for operators

- The relay forwards bytes between exactly two sockets in a room; it never writes payloads to disk.
- Frames larger than 512 kB are refused; a socket idle for more than 45 s is dropped.
- Rooms are removed when both seats leave, when empty for 15 minutes, or after 6 hours.
- There is no authentication beyond the room code and the two-seat cap. Do not put personal
  data you would not share with your guest into chat.
- Rate limiting is intentionally simple (connection cap per room); front it with `fail2ban` if
  you run it publicly for many people.

## What is *not* guaranteed

- Free tiers change. Oracle may reclaim idle instances; bandwidth is finite.
- No uptime promise. If the relay dies, the room ends; the app shows "reconnecting".
- Cross-network connectivity is proven only by the tests you can run yourself — see
  [NETWORK_TROUBLESHOOTING.md](NETWORK_TROUBLESHOOTING.md) and [TESTING.md](TESTING.md).
