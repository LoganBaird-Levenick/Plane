import json
import ssl
import tempfile
import unittest
from contextlib import AsyncExitStack
from pathlib import Path

from websockets.asyncio.client import connect
from websockets.asyncio.server import serve
from websockets.exceptions import InvalidStatus

from relay import Relay, identity, private_address


class RelayTest(unittest.IsolatedAsyncioTestCase):
    async def asyncSetUp(self):
        self.scope = AsyncExitStack()
        self.addAsyncCleanup(self.scope.aclose)
        server = Path(self.scope.enter_context(tempfile.TemporaryDirectory()))
        mobile = Path(self.scope.enter_context(tempfile.TemporaryDirectory()))
        remote, _ = identity(server, "127.0.0.1")
        bridge, _ = identity(mobile, "127.0.0.1")
        self.client = ssl.create_default_context(cafile=str(mobile / "cert.pem"))

        async def model(ws):
            await ws.send(json.dumps({"type": "session.queue_done"}))
            async for msg in ws:
                await ws.send(msg)
        backend = await self.scope.enter_async_context(serve(model, "127.0.0.1", 0, ssl=remote))
        relay = Relay("valid-token", backend.sockets[0].getsockname()[1], server / "cert.pem")
        service = await self.scope.enter_async_context(serve(relay.handle,"127.0.0.1",0,ssl=bridge,process_request=relay.authorize))
        self.url = "wss://127.0.0.1:%d/v1/realtime?mode=" % service.sockets[0].getsockname()[1]

    def phone(self, mode, token="valid-token"):
        return connect(self.url + mode, proxy=None, ssl=self.client,
                       additional_headers={"Authorization":"Bearer " + token})

    async def test_live_forwarding(self):
        for mode in ("chat","audio","video"):
            async with self.phone(mode) as ws:
                self.assertEqual(json.loads(await ws.recv())["type"], "session.queue_done")
                packet = json.dumps({"type":"input.append","input":{"audio":"AAAA","video_frames":["AAAA"]}})
                await ws.send(packet)
                self.assertEqual(await ws.recv(), packet)

    async def test_denied(self):
        for mode, token in [("admin","valid-token"), ("video","invalid-token")]:
            with self.assertRaises(InvalidStatus) as failure:
                async with self.phone(mode, token):
                    self.fail("Unexpectedly accepted")
            self.assertEqual(failure.exception.response.status_code, 403)

    def test_private_ip_only(self):
        self.assertEqual(private_address("192.168.0.12"), "192.168.0.12")
        for address in ("0.0.0.0","8.8.8.8","127.0.0.1"):
            with self.assertRaises(ValueError):
                private_address(address)
