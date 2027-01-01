# Test certificates (not a secret)

`server.pem` and `server-key.pem` are only valid for `10.0.2.2`, `127.0.0.1` and `localhost`.
They are signed by `test-ca.pem`, whose private key was thrown away, so nobody can issue other
certificates with it. Only debug builds trust this CA, and only for those three hosts. Release
builds do not contain it.
