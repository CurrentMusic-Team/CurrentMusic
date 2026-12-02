"""Read Netscape session cookies without exposing malformed lines in warnings/errors."""
from http.cookiejar import MozillaCookieJar
import warnings


def load_cookie_jar(path):
    jar = MozillaCookieJar(str(path))
    try:
        with warnings.catch_warnings():
            warnings.simplefilter('ignore')
            jar.load(ignore_discard=True, ignore_expires=True)
        for cookie in list(jar):
            # Browser exporters represent session cookies with either blank expiry or 0.
            if cookie.expires == 0:
                cookie.expires, cookie.discard = None, True
            if cookie.is_expired():
                jar.clear(cookie.domain, cookie.path, cookie.name)
    except Exception:
        raise ValueError('Invalid Netscape cookie file.') from None
    return jar
