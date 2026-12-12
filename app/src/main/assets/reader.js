// Sayfa okuyucu: sayfalama, konum, vurgular, çeviri, sesli okuma işareti, arama.
// Android tarafı: window.Bridge (ReaderBridge).
(function () {
  const SEL = "p, h1, h2, h3, h4, h5, h6, li, blockquote, pre, dt, dd, figcaption";
  const S = { paged: true, page: 0, gap: 0, ready: false, cols: 1 };
  const de = document.documentElement;
  const se = () => document.scrollingElement || de;

  function paras() {
    let list = Array.from(document.body.querySelectorAll(SEL))
      .filter((e) => !e.closest(".tr") && e.querySelectorAll(SEL).length === 0 && e.textContent.trim().length > 0);
    if (list.length === 0 && document.body.textContent.trim()) list = [document.body];
    list.forEach((e, i) => (e.dataset.pi = i));
    return list;
  }

  function pageWidth() { return window.innerWidth; }
  function pageCount() { return Math.max(1, Math.round(se().scrollWidth / pageWidth())); }

  function layout() {
    if (S.paged) {
      const m = parseFloat(getComputedStyle(de).getPropertyValue("--margin")) || 22;
      const w = window.innerWidth, h = window.innerHeight;
      S.cols = w > h && de.classList.contains("two") ? 2 : 1;
      de.classList.add("paged");
      document.body.style.columnWidth = (w / S.cols - 2 * m) + "px";
      document.body.style.columnGap = 2 * m + "px";
      document.body.style.height = (h - 2 * m) + "px";
    } else {
      de.classList.remove("paged");
      document.body.style.columnWidth = ""; document.body.style.columnGap = ""; document.body.style.height = "";
    }
  }

  function report() {
    if (!S.ready) return;
    let f;
    if (S.paged) f = pageCount() <= 1 ? 1 : S.page / (pageCount() - 1);
    else { const max = se().scrollHeight - window.innerHeight; f = max <= 0 ? 1 : se().scrollTop / max; }
    Bridge.onPosition(Math.max(0, Math.min(1, f)), S.paged ? S.page + 1 : 0, S.paged ? pageCount() : 0);
  }

  function goPage(p, animate) {
    S.page = Math.max(0, Math.min(p, pageCount() - 1));
    se().scrollTo({ left: S.page * pageWidth(), top: 0, behavior: animate ? "smooth" : "auto" });
    report();
  }

  window.Sayfa = {
    apply(json) {
      const s = JSON.parse(json);
      const r = de.style;
      r.setProperty("--fs", s.fontSize + "px");
      r.setProperty("--lh", s.lineHeight);
      r.setProperty("--margin", s.margin + "px");
      r.setProperty("--bg", s.bg); r.setProperty("--bg2", s.bg2 || s.bg); r.setProperty("--fg", s.fg); r.setProperty("--accent", s.accent); r.setProperty("--muted", s.muted);
      de.dataset.font = s.font;
      de.classList.toggle("justify", s.justify);
      de.classList.toggle("hyph", s.hyphenate);
      de.classList.toggle("plain", s.ignoreStyles);
      de.classList.toggle("two", s.twoColumns);
      S.anim = s.animation;
      const f = this.fraction();
      S.paged = s.paged;
      layout();
      if (S.ready) this.goTo(f);
    },
    init(fraction) {
      paras();
      layout();
      S.ready = true;
      setTimeout(() => this.goTo(fraction), 30);
      document.addEventListener("scroll", () => { clearTimeout(S.t); S.t = setTimeout(report, 150); }, { passive: true });
      window.addEventListener("resize", () => { const f = this.fraction(); layout(); this.goTo(f); });
      document.addEventListener("click", onTap, true);
    },
    fraction() {
      if (!S.ready) return 0;
      if (S.paged) return pageCount() <= 1 ? 0 : S.page / (pageCount() - 1);
      const max = se().scrollHeight - window.innerHeight; return max <= 0 ? 0 : se().scrollTop / max;
    },
    goTo(f) {
      if (S.paged) goPage(Math.round(f * (pageCount() - 1)), false);
      else { se().scrollTop = f * (se().scrollHeight - window.innerHeight); report(); }
    },
    next() {
      if (S.paged) { if (S.page < pageCount() - 1) goPage(S.page + 1, S.anim); else Bridge.nextChapter(); }
      else {
        const max = se().scrollHeight - window.innerHeight;
        if (se().scrollTop >= max - 4) Bridge.nextChapter();
        else se().scrollBy({ top: window.innerHeight * 0.88, behavior: S.anim ? "smooth" : "auto" });
      }
    },
    prev() {
      if (S.paged) { if (S.page > 0) goPage(S.page - 1, S.anim); else Bridge.prevChapter(); }
      else {
        if (se().scrollTop <= 4) Bridge.prevChapter();
        else se().scrollBy({ top: -window.innerHeight * 0.88, behavior: S.anim ? "smooth" : "auto" });
      }
    },
    end() { this.goTo(1); },
    selection() {
      const sel = window.getSelection();
      const text = sel ? sel.toString().trim() : "";
      let ctx = "";
      if (sel && sel.rangeCount) {
        const n = sel.getRangeAt(0).startContainer;
        const p = (n.nodeType === 1 ? n : n.parentElement).closest(SEL) || document.body;
        ctx = p.textContent.trim();
        const i = ctx.indexOf(text);
        if (i >= 0) { // seçimi içeren cümle
          const a = Math.max(ctx.lastIndexOf(".", i) + 1, 0);
          let b = ctx.indexOf(".", i + text.length); b = b < 0 ? ctx.length : b + 1;
          ctx = ctx.substring(a, b).trim();
        }
      }
      return JSON.stringify({ text, ctx });
    },
    clearSelection() { const s = window.getSelection(); if (s) s.removeAllRanges(); },
    highlights(json) {
      document.querySelectorAll("mark.hl").forEach((m) => { m.replaceWith(...m.childNodes); });
      const list = JSON.parse(json);
      const sel = window.getSelection();
      list.forEach((h) => {
        sel.removeAllRanges();
        const r0 = document.createRange(); r0.setStart(document.body, 0); r0.collapse(true); sel.addRange(r0);
        if (window.find(h.text, false, false, false, false, false, false)) {
          const r = sel.getRangeAt(0);
          const mark = document.createElement("mark");
          mark.className = "hl hl-" + h.color + (h.note ? " noted" : "");
          mark.dataset.id = h.id;
          try { mark.appendChild(r.extractContents()); r.insertNode(mark); } catch (e) {}
        }
      });
      sel.removeAllRanges();
      if (S.paged) goPage(S.page, false);
    },
    paragraphs() { return JSON.stringify(paras().map((e) => e.textContent.trim())); },
    firstVisible() {
      const ps = paras();
      for (let i = 0; i < ps.length; i++) {
        const r = ps[i].getBoundingClientRect();
        if (r.right > 0 && r.left < window.innerWidth && r.bottom > 0 && r.top < window.innerHeight) return i;
      }
      return 0;
    },
    translations(json) {
      const map = JSON.parse(json); const replace = map.__replace; delete map.__replace;
      const ps = paras();
      Object.keys(map).forEach((k) => {
        const p = ps[+k]; if (!p) return;
        let t = p.nextElementSibling;
        if (!t || !t.classList.contains("tr")) { t = document.createElement(p.tagName === "LI" ? "div" : "div"); t.className = "tr"; p.after(t); }
        t.textContent = map[k];
        p.classList.toggle("tr-hidden", !!replace);
      });
      if (S.paged) goPage(S.page, false);
    },
    clearTranslations() {
      document.querySelectorAll(".tr").forEach((t) => t.remove());
      document.querySelectorAll(".tr-hidden").forEach((t) => t.classList.remove("tr-hidden"));
      if (S.paged) goPage(S.page, false);
    },
    speaking(i) {
      document.querySelectorAll(".speaking").forEach((e) => e.classList.remove("speaking"));
      const p = paras()[i]; if (!p) return;
      p.classList.add("speaking");
      if (S.paged) {
        const x = p.getBoundingClientRect().left + se().scrollLeft;
        goPage(Math.floor(x / pageWidth()), false);
      } else p.scrollIntoView({ block: "center", behavior: "smooth" });
    },
    find(q) {
      const sel = window.getSelection(); sel.removeAllRanges();
      const r0 = document.createRange(); r0.setStart(document.body, 0); r0.collapse(true); sel.addRange(r0);
      if (window.find(q, false, false, false, false, false, false)) {
        const rect = sel.getRangeAt(0).getBoundingClientRect();
        if (S.paged) goPage(Math.floor((rect.left + se().scrollLeft) / pageWidth()), false);
        else se().scrollTop += rect.top - window.innerHeight / 3;
        return true;
      }
      return false;
    },
  };

  function onTap(e) {
    const t = e.target;
    const mark = t.closest && t.closest("mark.hl");
    if (mark) { e.preventDefault(); e.stopPropagation(); Bridge.onHighlightTap(mark.dataset.id); return; }
    const a = t.closest && t.closest("a[href]");
    if (a) { e.preventDefault(); e.stopPropagation(); Bridge.onLink(a.getAttribute("href")); return; }
    const sel = window.getSelection();
    if (sel && sel.toString().length > 0) return;
    const x = e.clientX / window.innerWidth;
    e.preventDefault(); e.stopPropagation();
    if (x < 0.3) window.Sayfa.prev(); else if (x > 0.7) window.Sayfa.next(); else Bridge.toggleMenu();
  }
})();
