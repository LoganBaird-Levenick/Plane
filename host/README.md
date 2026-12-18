# Pair a private MiniCPM-o 4.5 host

Plane runs the listed phone commands offline. Pair a trusted computer only to add voice conversation, typed model questions and live screen guidance. The Android app uses OpenBMB’s [Realtime V2 protocol](https://github.com/OpenBMB/MiniCPM-o-Demo/blob/47709a9210dfd71afa76c058e017fc8c4db5c8d2/docs-app/content/docs/en/realtime-api/overview.md).

## 1. Start the model

This example targets a Linux machine with one compatible NVIDIA GPU, Docker Compose, the NVIDIA Container Toolkit, OpenSSL, Python 3.11+ and a local copy of [the MiniCPM-o 4.5 model](https://huggingface.co/openbmb/MiniCPM-o-4_5). The [upstream project](https://github.com/OpenBMB/MiniCPM-o-Demo) documents its hardware and quantization choices. The commands use a fresh directory. Set the actual model path first.

```bash
export MODEL_HOST_PATH=/absolute/path/to/MiniCPM-o-4_5
git clone https://github.com/OpenBMB/MiniCPM-o-Demo.git
cd MiniCPM-o-Demo
git checkout 47709a9210dfd71afa76c058e017fc8c4db5c8d2
mkdir -p certs data
openssl req -x509 -newkey rsa:2048 -nodes -days 365 \
  -keyout certs/key.pem -out certs/cert.pem -subj "/CN=minicpm-o" \
  -addext 'subjectAltName=IP:127.0.0.1'
printf '%s\n' '{"recording":{"enabled":false}}' > plane-config.json
cat > plane-compose.yml <<'EOF'
services:
  gateway:
    volumes:
      - ./plane-config.json:/app/config.json:ro
EOF
export GATEWAY_HOST_PORT=127.0.0.1:8006
docker compose -f docker-compose.yml -f plane-compose.yml up -d --build gateway worker-backend-0
docker compose -f docker-compose.yml -f plane-compose.yml ps
docker compose -f docker-compose.yml -f plane-compose.yml exec gateway python -c 'from config import get_config; assert not get_config().recording.enabled'
```

Check that port 8006 is bound only to loopback, recording is disabled, and the GPU worker is healthy. The upstream demo normally records sessions. Keep the gateway private and check your server’s log settings before sending anything sensitive. Never place secrets, pairing strings, keys or recordings in Git.

## 2. Start the relay

From the Plane repository, change the two paths/addresses below for your computer. Connect both devices to the same trusted Wi-Fi. Allow inbound TCP 8765 from your phone only.

```bash
python3 -m venv .venv
.venv/bin/pip install -r host/requirements.txt
.venv/bin/python host/relay.py --lan 192.168.1.20 \
  --model-cert /absolute/path/to/MiniCPM-o-Demo/certs/cert.pem
```

The relay generates a short-lived certificate and a random bearer token, verifies the loopback server certificate and allows only chat, audio and video WebSocket paths. It forwards frames in memory. Keep the printed code private. Anyone with it and network access could use your model until the relay stops.

## 3. Connect the phone

1. Open Plane settings, paste the complete code and tap **Pair computer**. Grant local network permission when Android asks.
2. Type an open-ended question with the mic off. Then start the mic and wait for **Live**. Speak, then talk over the response. Try headphones if speaker feedback cuts off playback.
3. For screen guidance, mute first, then choose **Share screen and speak**. Select one non-sensitive app. Screen images go to the paired computer once per second. Android may also offer whole-screen capture, which can expose notifications and other apps. There is no general-purpose content redaction in this build.
4. Use the notification’s **Stop** action to close capture. Disconnect in settings and stop the relay with Ctrl+C to revoke its code. Restarting the relay requires a new pairing code.

Keep the model and relay on the trusted machine. A single GPU worker can be busy with a voice session. Mute before using typed model questions. Unpair to return to local-only use. The transport tests use a simulated model peer. Live inference, GPU latency, speech quality and device-specific echo cancellation need hardware validation.
