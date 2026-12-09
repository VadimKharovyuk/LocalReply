// Gmail-style search over the cached inbox list (runs entirely in the browser).
// Supported: free words (all must match), "exact phrase", from:x, subject:x, -word.

/** Splits a query into tokens, keeping "quoted phrases" together. */
function tokenize(query) {
    const tokens = [];
    const re = /(-?)(?:(from|subject):)?(?:"([^"]*)"|(\S+))/gi;
    let m;
    while ((m = re.exec(query)) !== null) {
        const text = (m[3] !== undefined ? m[3] : m[4] || "").toLowerCase().trim();
        if (text) {
            tokens.push({ negate: m[1] === "-", field: m[2] ? m[2].toLowerCase() : null, text });
        }
    }
    return tokens;
}

export function parseQuery(query) {
    return tokenize(query || "");
}

const lower = (value) => String(value || "").toLowerCase();

/** True when the item satisfies every token of the parsed query. */
export function matches(item, tokens) {
    if (!tokens.length) return true;
    const from = lower(item.fromName) + " " + lower(item.fromEmail);
    const subject = lower(item.subject);
    const all = from + " " + subject + " " + lower(item.summary);
    return tokens.every((token) => {
        const haystack = token.field === "from" ? from : token.field === "subject" ? subject : all;
        const found = haystack.includes(token.text);
        return token.negate ? !found : found;
    });
}
