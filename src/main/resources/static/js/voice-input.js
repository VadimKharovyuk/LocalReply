/**
 * Голосове введення для поля нотаток.
 *
 * Окремий ES-модуль: використовує Web Speech API браузера
 * (SpeechRecognition / webkitSpeechRecognition), тому не потребує бекенду.
 *
 * Важливо: розпізнавання виконує браузер. Chrome/Edge надсилають аудіо на
 * сервери Google, Safari — на сервери Apple. LocalReply отримує лише готовий
 * текст у полі вводу.
 */

const STORAGE_KEY = "localreply.voice.lang";
const DEFAULT_LANG = "uk-UA";

const MESSAGES = {
    "not-allowed": "Доступ до мікрофона заборонено. Дозвольте його в налаштуваннях браузера.",
    "service-not-allowed": "Браузер заблокував сервіс розпізнавання мовлення.",
    "audio-capture": "Мікрофон не знайдено. Перевірте підключення.",
    "no-speech": "Мовлення не розпізнано. Спробуйте ще раз.",
    "network": "Немає доступу до сервісу розпізнавання мовлення.",
    "aborted": ""
};

/**
 * @param {Object} options
 * @param {HTMLTextAreaElement} options.textarea  поле, куди дописується текст
 * @param {HTMLButtonElement} options.button     кнопка старт/стоп
 * @param {HTMLSelectElement} options.languageSelect  вибір мови (uk-UA / ru-RU)
 * @param {HTMLElement} options.status           рядок стану
 * @param {string} [options.storageKey]          ключ localStorage для мови
 * @returns {{toggle: Function, start: Function, stop: Function, isSupported: boolean, isListening: Function}}
 */
export function createVoiceInput(options) {
    const {
        textarea,
        button,
        languageSelect,
        status,
        storageKey = STORAGE_KEY
    } = options;

    if (!textarea || !button || !languageSelect || !status) {
        throw new Error("createVoiceInput: textarea, button, languageSelect and status are required");
    }

    const Recognition = window.SpeechRecognition || window.webkitSpeechRecognition;
    const supported = Boolean(Recognition);

    let recognition = null;
    let listening = false;
    let starting = false;
    let manualStop = false;
    let pendingInterim = "";

    restoreLanguage();

    if (!supported) {
        button.disabled = true;
        button.setAttribute("aria-disabled", "true");
        languageSelect.disabled = true;
        setStatus("Браузер не підтримує голосове введення. Скористайтеся Chrome, Edge або Safari.", "error");
        return {
            toggle: () => {},
            start: () => {},
            stop: () => {},
            isSupported: false,
            isListening: () => false
        };
    }

    button.addEventListener("click", toggle);
    languageSelect.addEventListener("change", onLanguageChange);
    window.addEventListener("pagehide", stop);
    document.addEventListener("visibilitychange", () => {
        if (document.visibilityState === "hidden") {
            stop();
        }
    });

    function restoreLanguage() {
        let saved = null;
        try {
            saved = localStorage.getItem(storageKey);
        } catch (_) {
            /* приватний режим */
        }
        const allowed = Array.from(languageSelect.options).map((option) => option.value);
        languageSelect.value = allowed.includes(saved) ? saved : DEFAULT_LANG;
    }

    function onLanguageChange() {
        try {
            localStorage.setItem(storageKey, languageSelect.value);
        } catch (_) {
            /* приватний режим */
        }
        if (listening) {
            stop();
            setStatus("Мову змінено. Натисніть мікрофон, щоб говорити далі.", "info");
        }
    }

    function getRecognition() {
        if (recognition) {
            return recognition;
        }
        recognition = new Recognition();
        recognition.continuous = true;
        recognition.interimResults = true;
        recognition.maxAlternatives = 1;
        recognition.lang = languageSelect.value;

        recognition.onstart = () => {
            starting = false;
            if (manualStop) {
                // Користувач натиснув «Зупинити», поки мікрофон ще запускався.
                manualStop = false;
                try {
                    recognition.stop();
                } catch (_) {
                    /* вже зупинено */
                }
                return;
            }
            listening = true;
            pendingInterim = "";
            button.classList.add("listening");
            button.setAttribute("aria-pressed", "true");
            setButtonLabel("Зупинити");
            setStatus("Слухаю…", "listening");
        };

        recognition.onresult = (event) => {
            let interim = "";
            for (let i = event.resultIndex; i < event.results.length; i += 1) {
                const result = event.results[i];
                const transcript = result[0] ? result[0].transcript : "";
                if (result.isFinal) {
                    const text = transcript.trim();
                    if (text) {
                        appendToTextarea(text);
                    }
                } else {
                    interim += transcript;
                }
            }
            pendingInterim = interim.trim();
            if (pendingInterim) {
                setStatus("…" + truncate(pendingInterim, 70), "listening");
            } else if (listening) {
                setStatus("Слухаю…", "listening");
            }
        };

        recognition.onerror = (event) => {
            const code = event && event.error ? event.error : "unknown";
            const message = MESSAGES[code];
            if (message === "") {
                return; // "aborted" — користувач сам зупинив
            }
            if (message) {
                setStatus(message, "error");
            } else {
                setStatus("Не вдалося розпізнати мовлення (" + code + ").", "error");
            }
        };

        recognition.onend = () => {
            starting = false;
            listening = false;
            button.classList.remove("listening");
            button.setAttribute("aria-pressed", "false");
            setButtonLabel("Наговорити");
            // Якщо браузер не встиг віддати фінальний результат — дописуємо останній interim.
            flushPendingInterim();
            if (status.dataset.kind === "listening") {
                setStatus(manualStop ? "" : "Готово.", manualStop ? "" : "info");
            }
            manualStop = false;
        };

        return recognition;
    }

    function toggle() {
        if (listening || starting) {
            stop();
        } else {
            start();
        }
    }

    function start() {
        if (listening || starting) {
            return;
        }
        const rec = getRecognition();
        rec.lang = languageSelect.value;
        manualStop = false;
        starting = true;
        setStatus("Запускаю мікрофон…", "info");
        try {
            rec.start();
        } catch (error) {
            starting = false;
            if (error && error.name === "InvalidStateError") {
                return;
            }
            setStatus("Не вдалося запустити мікрофон: " + (error.message || error.name), "error");
        }
    }

    function stop() {
        if (!recognition) {
            return;
        }
        manualStop = true;
        try {
            recognition.stop();
        } catch (_) {
            /* вже зупинено */
        }
    }

    function flushPendingInterim() {
        const text = pendingInterim.trim();
        pendingInterim = "";
        if (text) {
            appendToTextarea(text);
        }
    }

    function appendToTextarea(text) {
        const current = textarea.value;
        if (current.trimEnd().endsWith(text)) {
            return; // Chrome інколи повторює фінальний результат
        }
        const separator = current.length > 0 && !/[\s\n]$/.test(current) ? " " : "";
        textarea.value = current + separator + text;
        const end = textarea.value.length;
        try {
            textarea.setSelectionRange(end, end);
        } catch (_) {
            /* деякі браузери не дають виділення для невидимого поля */
        }
        textarea.dispatchEvent(new Event("input", { bubbles: true }));
    }

    function setButtonLabel(text) {
        const label = button.querySelector("[data-voice-label]");
        if (label) {
            label.textContent = text;
        } else {
            button.textContent = text;
        }
    }

    function setStatus(message, kind) {
        status.textContent = message || "";
        status.dataset.kind = kind || "";
        status.hidden = !message;
    }

    return {
        toggle,
        start,
        stop,
        isSupported: true,
        isListening: () => listening
    };
}

function truncate(value, maxLength) {
    return value.length <= maxLength ? value : value.slice(0, maxLength - 1) + "…";
}
