# keystore/

Real signing files live here **locally only** (git-ignored):

- `medlog-release.jks` — release keystore
- `signing.properties` — paths + passwords (see `signing.properties.example`)

**Back the keystore up** (password manager / encrypted drive). If it is lost, a new build
cannot be installed over the existing app — the data would have to be exported and the app
reinstalled.

Generate a new one (JDK `keytool`):

```bash
keytool -genkeypair -v -keystore keystore/medlog-release.jks -alias medlog \
  -keyalg RSA -keysize 3072 -validity 10000
```
