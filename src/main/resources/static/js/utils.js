// Pure formatting helpers.

export function formatDate(value) {
    if (!value) return "";
    const date = new Date(value);
    if (Number.isNaN(date.getTime())) return "";
    return date.toLocaleString("uk-UA", {
        day: "2-digit",
        month: "2-digit",
        year: "2-digit",
        hour: "2-digit",
        minute: "2-digit"
    });
}

export function formatBytes(bytes) {
    if (!bytes || bytes <= 0) {
        return "";
    }
    const gb = bytes / 1024 / 1024 / 1024;
    return gb >= 1 ? gb.toFixed(1) + " GB" : Math.max(1, Math.round(bytes / 1024 / 1024)) + " MB";
}
