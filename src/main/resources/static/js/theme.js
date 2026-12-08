// Theme: light by default, OS dark preference honoured, manual choice saved locally.
// Loaded synchronously in <head> so the right theme is set before first paint.
(function () {
    const KEY = "localreply-theme";
    const root = document.documentElement;
    const mq = window.matchMedia("(prefers-color-scheme: dark)");

    function saved() {
        try { const v = localStorage.getItem(KEY); return v === "light" || v === "dark" ? v : null; }
        catch (e) { return null; }
    }
    function effective() { return saved() || (mq.matches ? "dark" : "light"); }

    function paint() {
        const t = effective();
        const choice = saved();
        if (choice) root.setAttribute("data-theme", choice); else root.removeAttribute("data-theme");
        document.querySelectorAll("[data-theme-toggle]").forEach(btn => {
            const next = t === "dark" ? "світлу" : "темну";
            btn.textContent = t === "dark" ? "☀ Світла" : "☾ Темна";
            btn.title = "Перемкнути на " + next + " тему";
            btn.setAttribute("aria-label", btn.title);
        });
    }

    paint();
    mq.addEventListener("change", paint);
    document.addEventListener("DOMContentLoaded", () => {
        document.querySelectorAll("[data-theme-toggle]").forEach(btn => {
            btn.addEventListener("click", () => {
                const next = effective() === "dark" ? "light" : "dark";
                try { localStorage.setItem(KEY, next); } catch (e) { /* private mode */ }
                paint();
            });
        });
        paint();
    });
})();
