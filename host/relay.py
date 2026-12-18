"""A private, single-user transport for OpenBMB's MiniCPM-o Realtime V2 server."""
import argparse
import asyncio
import hashlib
import ipaddress
import logging
import secrets
import ssl
import subprocess
import tempfile
from http import HTTPStatus
from pathlib import Path

from websockets.asyncio.client import connect
from websockets.asyncio.server import serve
from websockets.exceptions import ConnectionClosed

MODES = {"/v1/realtime?mode=" + m for m in ("audio", "video", "chat")}


def identity(folder, ip):
    key, cert = folder / "key.pem", folder / "cert.pem"
    subprocess.run([
        "openssl", "req", "-new", "-x509", "-newkey", "ec",
        "-pkeyopt", "ec_paramgen_curve:prime256v1", "-nodes", "-days", "2",
        "-subj", "/CN=Plane", "-addext", "subjectAltName=IP:" + ip,
        "-keyout", str(key), "-out", str(cert)
    ], check=True, stderr=subprocess.PIPE)
    context = ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER)
    context.minimum_version = ssl.TLSVersion.TLSv1_2
    context.load_cert_chain(cert, key)
    digest = hashlib.sha256(ssl.PEM_cert_to_DER_cert(cert.read_text())).hexdigest()
    return context, digest


def private_address(value):
    ip = ipaddress.IPv4Address(value)
    if not any(ip in ipaddress.ip_network(prefix) for prefix in
               ("10.0.0.0/8", "172.16.0.0/12", "192.168.0.0/16")):
        raise ValueError("Specify the computer's private LAN IPv4 address")
    return str(ip)


class Relay:
    def __init__(self, token, port, cert):
        self.auth = "Bearer " + token
        self.port = port
        # Trust only the local demo's specified certificate. Its default CN is
        # minicpm-o, so explicitly verify the exact DER identity on loopback.
        self.upstream = ssl.SSLContext(ssl.PROTOCOL_TLS_CLIENT)
        self.upstream.check_hostname = False
        self.upstream.load_verify_locations(cafile=str(cert))
        self.peer = ssl.PEM_cert_to_DER_cert(cert.read_text())

    async def authorize(self, socket, request):
        values = request.headers.get_all("Authorization")
        if (request.path not in MODES or request.headers.get_all("Origin") or len(values) != 1
                or not secrets.compare_digest(values[0].encode(), self.auth.encode())):
            return socket.respond(HTTPStatus.FORBIDDEN, "Pair this device first.\n")

    async def handle(self, phone):
        path = phone.request.path
        try:
            async with connect(f"wss://127.0.0.1:{self.port}{path}", proxy=None,
                               ssl=self.upstream, max_size=2_000_000, compression=None,
                               open_timeout=8, close_timeout=2) as model:
                peer = model.transport.get_extra_info("ssl_object").getpeercert(binary_form=True)
                if not secrets.compare_digest(peer, self.peer):
                    raise ValueError("Upstream identity mismatch")
                tasks = {asyncio.create_task(pump(phone, model)),
                         asyncio.create_task(pump(model, phone))}
                try:
                    await asyncio.wait(tasks, return_when=asyncio.FIRST_COMPLETED)
                finally:
                    for task in tasks:
                        task.cancel()
                    await asyncio.gather(*tasks, return_exceptions=True)
        except (OSError, TimeoutError, ValueError, ConnectionClosed):
            await phone.close(1011, "Model connection unavailable")


async def pump(source, destination):
    async for data in source:
        if not isinstance(data, str):
            await source.close(1003, "Text frames only")
            return
        await destination.send(data)


async def main(args):
    ip = private_address(args.lan)
    if not 1024 <= args.port <= 65535:
        raise ValueError("Invalid port")
    token = secrets.token_urlsafe(32)
    relay = Relay(token, args.model_port, args.model_cert)
    with tempfile.TemporaryDirectory() as folder:
        context, digest = identity(Path(folder), ip)
        async with serve(relay.handle, ip, args.port, process_request=relay.authorize,
                         ssl=context, compression=None, max_size=1_000_000, max_queue=4,
                         ping_interval=5, ping_timeout=5, close_timeout=2):
            print("Paste the following private code into Plane settings. Stop this relay to revoke it.", flush=True)
            print(f"plane:{ip}:{args.port}:{digest}:{token}", flush=True)
            await asyncio.Future()


if __name__ == "__main__":
    logging.getLogger("websockets").setLevel(logging.CRITICAL)
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument("--lan", required=True, help="Private IPv4 address of this computer")
    cli.add_argument("--port", type=int, default=8765)
    cli.add_argument("--model-port", type=int, default=8006)
    cli.add_argument("--model-cert", type=Path, required=True, help="MiniCPM-o-Demo certs/cert.pem")
    try:
        asyncio.run(main(cli.parse_args()))
    except KeyboardInterrupt:
        pass
