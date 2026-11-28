import asyncio
import logging

from proxy.config import proxy_config
from proxy.tg_ws_proxy import _run


class Session:
    def __init__(self):
        self.loop = None
        self.stop_event = None

    def run(self, secret, listener):
        asyncio.run(self._run(secret, listener))

    async def _run(self, secret, listener):
        self.stop_event = asyncio.Event()
        self.loop = asyncio.get_running_loop()
        try:
            if listener.isStopped():
                return
            logging.getLogger('tg-mtproto-proxy').setLevel(logging.WARNING)
            proxy_config.host = '127.0.0.1'
            proxy_config.port = 0
            proxy_config.secret = secret
            proxy_config.dc_redirects = {}
            proxy_config.fallback_cfproxy = False
            proxy_config.telegram_only = True
            await _run(self.stop_event, listener.onListening)
        finally:
            self.loop = None

    def stop(self):
        loop = self.loop
        if loop is None:
            return
        try:
            loop.call_soon_threadsafe(self.stop_event.set)
        except RuntimeError:
            if not loop.is_closed():
                raise
