import asyncio
import hashlib
import os
import socket
import struct
import unittest
from unittest.mock import patch

from cryptography.hazmat.primitives.ciphers import Cipher, algorithms, modes
from proxy.config import proxy_config
from proxy.pool import ws_pool
from proxy.utils import DC_DEFAULT_IPS
from proxy.raw_websocket import RawWebSocket
from relay_proxy import Session


def cipher(key_and_iv, secret=b''):
    key, iv = key_and_iv[:32], key_and_iv[32:]
    if secret:
        key = hashlib.sha256(key + secret).digest()
    return Cipher(algorithms.AES(key), modes.CTR(iv)).encryptor()


class LocalProxyTest(unittest.IsolatedAsyncioTestCase):
    async def test_dns_failure_retries_websocket_at_telegram_ip(self):
        domain = 'kws1.web.telegram.org'
        websocket = object()
        with patch.object(proxy_config, 'telegram_only', True), patch.object(
            RawWebSocket, 'connect', side_effect=[socket.gaierror(), websocket]
        ) as connect:
            self.assertIs(await ws_pool.get(1, False), websocket)
        self.assertEqual([call.args for call in connect.await_args_list],
                         [(domain, domain), (DC_DEFAULT_IPS[1], domain)])

    async def test_encrypted_round_trip_and_shutdown(self):
        secret = os.urandom(16)
        frame = struct.pack('<I', 4) + b'ping'
        ready = asyncio.get_running_loop().create_future()

        class Listener:
            def isStopped(self):
                return False

            def onListening(self, port):
                ready.set_result(port)

        assert_equal = self.assertEqual

        class TelegramWebSocket:
            def __init__(self):
                self.reply = asyncio.Queue()

            async def send_init(self, header):
                keys = header[8:56]
                self.decrypt = cipher(keys)
                decoded = self.decrypt.update(header)
                assert_equal(decoded[56:62], b'\xdd\xdd\xdd\xdd\x02\x00')
                self.encrypt = cipher(keys[::-1])

            async def send(self, ciphertext):
                assert_equal(self.decrypt.update(ciphertext), frame)
                self.reply.put_nowait(self.encrypt.update(frame))

            async def recv(self):
                return await self.reply.get()

            async def close(self):
                pass

        session = Session()
        with patch.object(RawWebSocket, 'connect', return_value=TelegramWebSocket()) as connect:
            running = asyncio.create_task(session._run(secret.hex(), Listener()))
            try:
                port = await asyncio.wait_for(ready, 5)
                reader, writer = await asyncio.open_connection('127.0.0.1', port)
                try:
                    header = bytearray(os.urandom(64))
                    keys = header[8:56]
                    header[56:62] = b'\xdd\xdd\xdd\xdd\x02\x00'
                    encrypt = cipher(keys, secret)
                    header[56:] = encrypt.update(bytes(header))[56:]
                    writer.write(header + encrypt.update(frame))
                    await writer.drain()
                    response = await asyncio.wait_for(reader.readexactly(len(frame)), 5)
                    self.assertEqual(cipher(keys[::-1], secret).update(response), frame)
                finally:
                    writer.close()
                    await writer.wait_closed()
                connect.assert_awaited_once_with(
                    'kws2.web.telegram.org', 'kws2.web.telegram.org', timeout=5, path='/apiws'
                )
            finally:
                session.stop()
                await asyncio.wait_for(running, 5)

        with self.assertRaises(ConnectionRefusedError):
            await asyncio.open_connection('127.0.0.1', port)


if __name__ == '__main__':
    unittest.main()
