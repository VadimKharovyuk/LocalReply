// Shared application state and DOM helper.

export const CATEGORY_LABELS = {
    CLIENT: "Клієнт",
    NEEDS_REPLY: "Потрібна відповідь",
    INFO: "Інформація",
    OUTREACH_SPAM: "Спам / outreach",
    OTHER: "Інше"
};

export const state = {
    authorized: false,
    configured: false,
    canWrite: false,
    busy: false,
    analyzing: false,
    cancelling: false,
    jobId: null,
    jobTimer: null,
    filter: "ALL",
    query: "",
    currentThreadId: null,
    items: [],
    models: [],
    defaultModel: "",
    selectedModel: "",
    voiceInput: null,
    chatHistory: []
};

export const $ = (id) => document.getElementById(id);
