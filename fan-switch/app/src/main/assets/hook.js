// Runs on Sensi's sign-in page: notices the key Sensi hands back after you sign in. It never looks at the password box.
(function () {
  if (window.__fanSwitch) return;
  var got = window.__fanSwitch = { key: '' };
  function look(s) {
    try {
      if (s && typeof s !== 'string') s = JSON.stringify(s);
      if (!s || s.indexOf('refresh_token') < 0) return;
      var m = /"refresh_token"\s*:\s*"([^"]+)"/.exec(s);
      if (m) got.key = m[1];
    } catch (e) { }
  }
  var f = window.fetch;
  if (f) window.fetch = function () {
    var p = f.apply(this, arguments);
    p.then(function (r) { r.clone().text().then(look, function () { }); }, function () { });
    return p;
  };
  var send = XMLHttpRequest.prototype.send;
  XMLHttpRequest.prototype.send = function () {
    var x = this;
    x.addEventListener('load', function () {
      try {
        var t = x.responseType;
        if (t === '' || t === 'text') look(x.responseText);
        else if (t === 'json') look(x.response);
      } catch (e) { }
    });
    return send.apply(this, arguments);
  };
  got.read = function () {
    if (!got.key) try {
      [localStorage, sessionStorage].forEach(function (st) {
        for (var i = 0; i < st.length; i++) {
          var k = st.key(i), v = st.getItem(k);
          if (/^refresh_?token$/i.test(k) && v) got.key = v.replace(/^"|"$/g, '');
          else look(v);
        }
      });
    } catch (e) { }
    return got.key;
  };
})();
