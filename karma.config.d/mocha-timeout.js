// The browser runner uses Mocha's 2 second default, even with a longer coroutine
// timeout. Network checks may need several TLS handshakes on slower machines.
config.client = config.client || {};
config.client.mocha = Object.assign({}, config.client.mocha, { timeout: 60000 });
