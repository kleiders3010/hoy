package com.jurisgames.hoy.ui

import java.util.Locale

/**
 * The app's words in the device's language: English, or Spanish (Latin American, "vos") when the device is set to
 * Spanish. Each English text is its own key; anything not in [ES] stays English. Placeholders are `{name}`.
 * The choice is made once at start; `-Dkt.lang=es|en` overrides it (tests).
 */
object Lang {
    @Volatile var spanish: Boolean = pick()

    fun pick(): Boolean = (System.getProperty("kt.lang")?.takeIf { it.isNotEmpty() } ?: Locale.getDefault().language) == "es"

    /** For day and month names. */
    val locale: Locale get() = if (spanish) Locale.forLanguageTag("es-419") else Locale.ENGLISH
}

fun tr(en: String): String = if (Lang.spanish) ES[en] ?: en else en

fun tr(en: String, vararg args: Pair<String, Any?>): String {
    var s = tr(en)
    for ((k, v) in args) s = s.replace("{$k}", v.toString())
    return s
}

/**
 * What an error says to the person: the engine's own words only when they are a known, worded message (a key of
 * [ES]), else [fallback], which says what to do next. Raw engine text never reaches the screen (cold UX review U-T10).
 */
fun userError(e: Throwable?, fallback: String): String {
    // The engine's own text (the generated exception's `message` is "msg=…", which matched no key before).
    val m = ((e as? com.jurisgames.hoy.core.KtException.Failed)?.msg ?: e?.message)?.trim()
    // U-S10: an engine message is never shown as is (English showed the raw text); it names the real menu item.
    CORE_WORDS[m]?.let { return tr(it) }
    // U-C8 (Ciclo review, general): nothing else the engine says is shown; the fallback says what to do next.
    // Not kept for Diagnostics: its export promises no user content, and a raw error may quote some.
    return fallback
}

/** The engine's messages that reach people, in the app's own words (the keys are the engine's text). */
val CORE_WORDS: Map<String?, String> = mapOf(
    "not a backup file" to "This isn't a Hoy backup file.", // built: the engine's message, matched in userError
    "wrong backup password" to "Wrong backup password.",
    "password too short" to "The password is too short.", // built: the engine's message, matched in userError
    "no link code found for these words: check them, or it may have expired" to "No link code has these words. Check them; a code also stops working after a while.", // built: the engine's message, matched in userError
    "This is a device link code, not an invite. Open ☰ › Link to my other device." to "That is a link code: type it with Enter a link code, on the first screen or in the menu.", // built: the engine's message, matched in userError
    "This is an invite to a home, not a device link. Open ☰ › Join a shared home." to "That is an invite from another app. In Hoy, tap Enter a link code and type the code your other device shows.", // built: the engine's message, matched in userError
    "This isn't a Hoy backup file." to "This isn't a Hoy backup file.",
)

/** Day and month names without the trailing dot some languages put on short forms ("vie." -> "vie"). */
fun shortName(s: String): String = s.replace(".", "")

/** The other device's summary ("Pixel 7 · 2 journals (My journal, Dreams)") is made in its language; Hoy 1.0.0
 * still says "lists" there, which is shown as journals too (U-H4). */
fun trSummary(s: String): String {
    val en = s.replace("no lists yet", "no journals yet").replace(Regex("""\b1 list \("""), "1 journal (").replace(Regex("""\b(\d+) lists \("""), "$1 journals (")
    return if (!Lang.spanish) en else en
        .replace("no journals yet", "todavía sin diarios")
        .replace(Regex("""\b1 journal \("""), "1 diario (")
        .replace(Regex("""\b(\d+) journals \("""), "$1 diarios (")
        .replace("a device", "un dispositivo")
}

val ES: Map<String, String> = mapOf(
    "Open Hoy to see it" to "Abrí Hoy para verlo",
    "Wrong backup password." to "La contraseña de la copia no es correcta.",
    "The password is too short." to "La contraseña es muy corta.",
    "No link code has these words. Check them; a code also stops working after a while." to "Ningún código de vínculo tiene esas palabras. Revisalas; un código también deja de funcionar después de un tiempo.",
    "Save a backup file" to "Guardar un archivo de copia",
    "Backup saved" to "Copia guardada",
    "Couldn't save the backup" to "No se pudo guardar la copia",
        "Tell me when someone adds an entry" to "Avisarme cuando alguien anota algo",
    "Undo someone's changes…" to "Deshacer cambios de alguien…",
    "Someone" to "Alguien",
    "OK" to "OK",
    "This isn't a Hoy backup file." to "No es un archivo de copia de Hoy.",
    "Light or dark" to "Claro u oscuro",
    "Same as the system" to "Igual que el sistema",
    "Light" to "Claro",
    "Dark" to "Oscuro",
    "Advanced" to "Avanzado",
    "Lets this device pass along encrypted updates for other Hoy users. It can't read them. Uses some data and battery." to "Deja que este dispositivo pase actualizaciones cifradas de otras personas que usan Hoy. No las puede leer. Usa algo de datos y batería.",
    "When on, other Hoy users whose devices can't reach each other directly can connect through this computer. Everything stays encrypted." to "Si está activado, otras personas que usan Hoy y cuyos dispositivos no se alcanzan directamente pueden conectarse a través de esta computadora. Todo sigue cifrado.",
    "Free and open source. No ads, no account." to "Gratis y de código abierto. Sin anuncios, sin cuenta.",
    "Source code" to "Código fuente",
    "Privacy" to "Privacidad",
    "Couldn't save. Try again." to "No se pudo guardar. Probá de nuevo.",
    "Backup password" to "Contraseña de la copia",
    "Change backup password" to "Cambiar la contraseña de la copia",
    "Backups will need this password to open, also on a new phone. If you forget it, they can't be opened." to "Las copias van a pedir esta contraseña para abrirse, también en un teléfono nuevo. Si la olvidás, no se pueden abrir.",
    "Password" to "Contraseña",
    "Repeat it" to "Repetila",
    "At least {n} characters" to "Al menos {n} caracteres",
    "The passwords don't match" to "Las contraseñas no coinciden",
    "Remove password" to "Quitar la contraseña",
    "Your backup has a password" to "Tu copia tiene contraseña",
    "That password doesn't open this backup." to "Esa contraseña no abre esta copia.",
    "wrong backup password" to "Contraseña de la copia incorrecta",
    "password too short" to "La contraseña es muy corta", // built: the engine's message, matched in userError
    "Restore" to "Restaurar",
    "Change it" to "Cambiarla",
    "Set one" to "Poner una",
    // lists and tasks
    "Menu" to "Menú",
    "More" to "Más",
    "Done" to "Listo",
    "Undo" to "Deshacer",
    "Close" to "Cerrar",
    "Cancel" to "Cancelar",
    "Save" to "Guardar",
    "Create" to "Crear",
    "Name" to "Nombre",
    "Next" to "Siguiente",
    "Remove" to "Quitar",
    "Deleted {name}" to "Se borró {name}",
    "Rename" to "Cambiar nombre",
    "Color and icon" to "Color e ícono",
    "Share" to "Compartir",
    "Today" to "Hoy",
    "Yesterday" to "Ayer",

    // details

    // appearance and settings
    "{name} (you)" to "{name} (vos)",
    "More colors…" to "Más colores…",
    "Grey" to "Gris", "Red" to "Rojo", "Orange" to "Naranja", "Yellow" to "Amarillo", "Green" to "Verde",
    "Teal" to "Verde azulado", "Blue" to "Azul", "Purple" to "Violeta", "Pink" to "Rosa",
    "Soft" to "Suave",
    "Normal" to "Normal",
    "Vivid" to "Intenso",
    "None" to "Ninguno",
    "Settings" to "Ajustes",
    "Sync in the background" to "Sincronizar en segundo plano",
    "Help others sync" to "Ayudar a otros a sincronizar",
    "On Wi-Fi while charging (and on Wi-Fi while open)" to "Con Wi-Fi mientras carga (y con Wi-Fi con la app abierta)",
    "On Wi-Fi while the app is open" to "Con Wi-Fi con la app abierta",
    "On" to "Siempre",
    "Off" to "Nunca",
    "Relay connections for others" to "Pasar conexiones de otros",
    "Start with computer" to "Abrir al iniciar la computadora",
    "Appearance" to "Apariencia",
    "Use wallpaper colors" to "Usar los colores del fondo de pantalla",
    "Thanks! Your message was sent." to "¡Gracias! Tu mensaje se envió.",
    "Version {v}" to "Versión {v}",
    "Diagnostics" to "Diagnóstico",
    "Export log" to "Exportar registro",
    "Copied" to "Copiado",

    // feedback
    "Send feedback" to "Enviar comentarios",
    "See what's sent" to "Ver qué se envía",
    "Hide what's sent" to "Ocultar qué se envía",
    "Something isn't working" to "Algo no funciona",
    "An idea" to "Una idea",
    "Something else" to "Otra cosa",
    "Too many reports from this network today. Please try again tomorrow, or write to hello@jurisgames.com." to
        "Demasiados mensajes desde esta red hoy. Probá de nuevo mañana o escribí a hello@jurisgames.com.",
    "That email doesn't look right." to "Ese email no parece correcto.",
    "The technical details are too big. Untick them and send again." to "Los detalles técnicos son demasiado grandes. Destildalos y enviá de nuevo.",
    "It couldn't be sent. Check your connection and try again, or write to hello@jurisgames.com." to
        "No se pudo enviar. Revisá la conexión y probá de nuevo, o escribí a hello@jurisgames.com.",
    "Write a few words first." to "Escribí algunas palabras primero.",
    "Sending…" to "Enviando…",
    "Send" to "Enviar",
    "It goes to the person who makes this app. Thanks for helping!" to "Le llega a quien hace esta app. ¡Gracias por ayudar!",
    "What happened, or what would make it better?" to "¿Qué pasó, o qué la haría mejor?",
    "Your email, if you'd like an answer (optional)" to "Tu email, si querés una respuesta (opcional)",
    "Include technical details" to "Incluir detalles técnicos",
    "Sync state, relays, storage sizes, app version and system. Never your budget, entries or names." to
        "Estado de la sincronización, relays, tamaños guardados, versión de la app y sistema. Nunca tu presupuesto, movimientos ni nombres.",

    // sharing, joining, linking devices
    "Not found yet. You can close this: the app keeps looking and tells you when you're in." to
        "Todavía no apareció. Podés cerrar esto: la app sigue buscando y te avisa cuando entres.",
    "Asked to join {group} (from {who}). You're let in as soon as they're online." to
        "Pediste entrar a {group} (de {who}). Entrás apenas esa persona esté conectada.",
    "On your other device, open ☰ › Link this device, then enter this code or scan it." to
        "En tu otro dispositivo abrí ☰ › Vincular este dispositivo y escribí este código o escanealo.",
    "Anyone with this link or code can open this budget and join, until it expires. Share it only with the people you invite." to
        "Cualquiera con este enlace o código puede abrir este presupuesto y unirse, hasta que venza. Compartilo solo con quienes invitás.",
    "Linking: this device joins your other one as soon as it's online" to "Vinculando: este dispositivo se une al otro apenas esté conectado",
    "Update" to "Actualizar",
    "A newer version is available to use certain features" to "Hay una versión nueva para usar algunas funciones",
    "Version {v} is available" to "Ya está la versión {v}",
    "New device linked: {name}" to "Nuevo dispositivo vinculado: {name}",
    "a device" to "un dispositivo",
    "Remove it" to "Quitarlo",
    "Keep it" to "Dejarlo",
    "Link copied" to "Enlace copiado",
    "Copy link" to "Copiar enlace",
    "Code copied" to "Código copiado",
    "Copy code" to "Copiar código",
    "Hide QR code" to "Ocultar código QR",
    "Show QR code" to "Mostrar código QR",
    "Works until {date}" to "Sirve hasta el {date}",
    "Looking…" to "Buscando…",
    "Linking gives that device everything: all the budgets on this device, and a place in every budget you share. Only go on if you made this code yourself on your other device." to
        "Vincular le da todo a ese dispositivo: todos los presupuestos de este dispositivo y un lugar en cada presupuesto que compartís. Seguí solo si hiciste este código vos en tu otro dispositivo.",
    "It calls itself “{name}” ({summary})" to "Se llama a sí mismo “{name}” ({summary})",
    "For safety, a device is linked only with the code shown on your other device: type it or scan it here." to
        "Por seguridad, un dispositivo se vincula solo con el código que muestra tu otro dispositivo: escribilo o escanealo acá.",
    "That code didn't work. Check it on your other device." to "Ese código no funcionó. Revisalo en tu otro dispositivo.",
    "Linking: this device joins as soon as your other one is online" to "Vinculando: este dispositivo se une apenas el otro esté conectado",
    "Couldn't link. Try again." to "No se pudo vincular. Probá de nuevo.",
    "Link" to "Vincular",
    "Code or link from your other device" to "Código o enlace de tu otro dispositivo",
    "Scan QR code" to "Escanear código QR",
    // messages from the core
    "no link code found for these words: check them, or it may have expired" to "No hay un código de vínculo con esas palabras: revisalas, o puede haber vencido", // built: the engine's message, matched in userError

    // undo someone's changes
    "Nothing to undo" to "No hay nada para deshacer",

    // phone and computer
    "Changes by others" to "Cambios de otros",
    "Joining" to "Uniéndote",
    "joined" to "se unió",
    " and " to " y ",
    "Couldn't read that image" to "No se pudo leer esa imagen",
    "Updates only while the app is open" to "Solo se actualiza con la app abierta",
    "This phone is stopping Tasks from syncing in the background, so shared lists only update while the app is open. To fix it, allow background activity for Tasks in its battery settings." to
        "Este teléfono no deja que Tasks se sincronice en segundo plano, así que las listas compartidas solo se actualizan con la app abierta. Para arreglarlo, permití la actividad en segundo plano de Tasks en sus ajustes de batería.",
    "Battery settings" to "Ajustes de batería",
    "Not now" to "Ahora no",
    "Allow Tasks to set alarms so reminders ring exactly when you asked. Without it they still come, maybe a few minutes late." to
        "Permití que Tasks ponga alarmas para que los recordatorios suenen justo a la hora pedida. Sin eso igual llegan, quizás unos minutos tarde.",
    "Reminders" to "Recordatorios",
    "Sync now" to "Sincronizar ahora",
    "Quit" to "Salir",
    "Add an image" to "Agregar una imagen",
    "Restore from a backup file" to "Restaurar desde un archivo de copia",
    // budgets (Cada)
    "Open Hoy" to "Abrir Hoy",
    // theme names come from the core (appearance.rs) and are shown with tr(t.name)
    "Default" to "Predeterminado", // built: theme name from the core
    "Forest" to "Bosque", // built: theme name from the core
    "Ocean" to "Océano", // built: theme name from the core
    "Sunset" to "Atardecer", // built: theme name from the core
    "Paper" to "Papel", // built: theme name from the core
    // ---- Hoy ----
    "Sync state, relays, storage sizes, app version and system. Never your journal, entries or names." to "Estado de sincronización, relays, tamaños, versión de la app y sistema. Nunca tu diario, tus entradas ni nombres.",
    "Turn on" to "Activar",
    "No thanks" to "No, gracias",
    "At" to "A las",
    "Journals" to "Diarios",
    "New journal" to "Diario nuevo",
    "Please update to keep syncing your devices: {v}" to "Actualizá para que tus dispositivos sigan sincronizando: {v}",
    "Restored from a backup: your journal is back" to "Restaurado desde una copia: tu diario volvió",
    "Restored from a backup: {n} of your journals are back" to "Restaurado desde una copia: volvieron {n} de tus diarios",
    "Rename journal" to "Cambiar el nombre del diario",
    "Linking gives that device everything: all the journals on this device and every entry in them. Only go on if you made this code yourself on your other device." to "Vincular le da todo a ese dispositivo: todos los diarios de este dispositivo y cada entrada que tienen. Seguí solo si hiciste este código vos en tu otro dispositivo.",
    ". The journal on this device is added to them." to ". El diario de este dispositivo se suma a los suyos.",
    ". The {n} journals on this device are added to them." to ". Los {n} diarios de este dispositivo se suman a los suyos.",
    "Awful" to "Pésimo",
    "Bad" to "Mal",
    "Okay" to "Más o menos",
    "Good" to "Bien",
    "Great" to "Genial",
    "1 entry this month" to "1 entrada este mes",
    "{n} entries this month" to "{n} entradas este mes",
    "1 year ago" to "Hace 1 año",
    "{n} years ago" to "Hace {n} años",
    "Entry deleted" to "Entrada borrada",
    "Back" to "Volver",
    "Calendar" to "Calendario",
    "Search" to "Buscar",
    "Daily reminder" to "Recordatorio diario",
    "Lock Hoy" to "Bloquear Hoy",
    "Export as Markdown files (zip)" to "Exportar como archivos Markdown (zip)",
    "Export as one JSON file" to "Exportar como un archivo JSON",
    "Import a Hoy JSON file" to "Importar un archivo JSON de Hoy",
    "Nothing new: those entries are already here" to "Nada nuevo: esas entradas ya están acá",
    "Added 1 entry" to "Se agregó 1 entrada",
    "Added {n} entries" to "Se agregaron {n} entradas",
    "That isn't a Hoy JSON export." to "Eso no es una exportación JSON de Hoy.",
    "Delete journal" to "Borrar el diario",
    "New entry" to "Entrada nueva",
    "How was today?" to "¿Cómo estuvo hoy?",
    "Tap to write. It saves as you type." to "Tocá para escribir. Se guarda mientras escribís.",
    "On this day" to "Un día como hoy",
    "Previous month" to "Mes anterior",
    "Next month" to "Mes siguiente",
    "No entries this month" to "No hay entradas este mes",
    "1 entry" to "1 entrada",
    "{n} entries" to "{n} entradas",
    "Write about today" to "Escribir sobre hoy",
    "Write about this day" to "Escribir sobre este día",
    "Words, or #tag" to "Palabras o #etiqueta",
    "Clear" to "Borrar",
    "Mood" to "Ánimo",
    "Nothing to search yet." to "Todavía no hay nada para buscar.",
    "Search titles, text and tags. Accents and capitals don't matter." to "Busca en títulos, texto y etiquetas. No importan los acentos ni las mayúsculas.",
    "Nothing found." to "No se encontró nada.",
    "Saved" to "Guardado",
    "Change the day" to "Cambiar el día",
    "Delete entry" to "Borrar la entrada",
    "Title (optional)" to "Título (opcional)",
    "What happened that day?" to "¿Qué pasó ese día?",
    "Remove {tag}" to "Quitar {tag}",
    "Add a tag" to "Agregar una etiqueta",
    "Or type #word anywhere in the text." to "O escribí #palabra en cualquier parte del texto.",
    "My journal" to "Mi diario",
    "A private journal on your phone and your computer." to "Un diario privado en tu celu y tu compu.",
    "No account and no cloud: your devices sync with each other, encrypted end to end." to "Sin cuenta y sin nube: tus dispositivos se sincronizan entre ellos, con cifrado de extremo a extremo.",
    "Start writing" to "Empezar a escribir",
    "Already writing in Hoy on another device?" to "¿Ya escribís en Hoy en otro dispositivo?",
    "A minute for today? Write a few lines in Hoy." to "¿Un minuto para hoy? Escribí unas líneas en Hoy.",
    "Notifications are off for Hoy, so this won't ring." to "Las notificaciones de Hoy están apagadas, así que esto no va a sonar.",
    "A daily reminder to write" to "Un recordatorio diario para escribir",
    "Skipped on days you already wrote. It never shows what you wrote." to "No suena los días que ya escribiste. Nunca muestra lo que escribiste.",
    "Set a screen lock on this phone first (a PIN, pattern, fingerprint or face), then come back here." to "Primero poné un bloqueo de pantalla en este celu (PIN, patrón, huella o cara) y después volvé acá.",
    "Ask for my screen lock when Hoy opens" to "Pedir mi bloqueo de pantalla al abrir Hoy",
    "Hoy asks again after it has been in the background for a minute. Without your screen lock, Hoy shows nothing." to "Hoy lo vuelve a pedir después de un minuto en segundo plano. Sin tu bloqueo de pantalla, Hoy no muestra nada.",
    "Hoy reminder" to "Recordatorio de Hoy",
    "Unlock Hoy" to "Desbloquear Hoy",
    "Hoy is locked" to "Hoy está bloqueado",
    "Unlock" to "Desbloquear",
    "Export" to "Exportar",
    "Couldn't save the file" to "No se pudo guardar el archivo",
    "Couldn't read that file" to "No se pudo leer ese archivo",
    "Share link" to "Compartir el link",
    "This phone is stopping Hoy from syncing in the background, so your other devices only get new entries while the app is open. To fix it, allow background activity for Hoy in its battery settings." to "Este teléfono no deja que Hoy sincronice en segundo plano, así que tus otros dispositivos solo reciben las entradas nuevas con la app abierta. Para arreglarlo, permití la actividad en segundo plano de Hoy en los ajustes de batería.",
    // cold UX review 2026-11-29 (U-H1..U-H22)
    "Nothing new in that backup: its entries are already here" to "Nada nuevo en esa copia: sus entradas ya están acá",
    "Added 1 entry from the backup" to "Se agregó 1 entrada de la copia",
    "Added {n} entries from the backup" to "Se agregaron {n} entradas de la copia",
    "Added {n} entries from the backup ({j} new journals)" to "Se agregaron {n} entradas de la copia ({j} diarios nuevos)",
    "That is a journal export, not a backup. Open the journal's ⋮ menu › Import a Hoy JSON file." to "Eso es una exportación de un diario, no una copia de seguridad. Abrí el menú ⋮ del diario › Importar un archivo JSON de Hoy.",
    "That is a Markdown export (a zip), not a backup. Pick a .ktbackup file." to "Eso es una exportación en Markdown (un zip), no una copia de seguridad. Elegí un archivo .ktbackup.",
    "Restore failed: that file isn't a Hoy backup." to "No se pudo restaurar: ese archivo no es una copia de seguridad de Hoy.",
    "Deleted {name} and its 1 entry, on all your devices" to "Se borró {name} y su entrada, en todos tus dispositivos",
    "Deleted {name} and its {n} entries, on all your devices" to "Se borró {name} y sus {n} entradas, en todos tus dispositivos",
    "Deleted {name} and its 1 entry" to "Se borró {name} y su entrada",
    "Deleted {name} and its {n} entries" to "Se borró {name} y sus {n} entradas",
    "Show a link code" to "Mostrar un código para vincular",
    "On your other device, open Hoy and tap Enter a link code (on its first screen or in its menu), then type this code or scan it." to "En tu otro dispositivo abrí Hoy y tocá Escribir un código para vincular (en su primera pantalla o en su menú), y escribí este código o escanealo.",
    "Enter a link code" to "Escribir un código para vincular",
    "Your devices ({n})" to "Tus dispositivos ({n})",
    "Deleted journals" to "Diarios borrados",
    "Nothing here." to "No hay nada acá.",
    "Put back" to "Recuperar",
    "Your devices" to "Tus dispositivos",
    "These devices have your journals and get every new entry." to "Estos dispositivos tienen tus diarios y reciben cada entrada nueva.",
    "{name} (this device)" to "{name} (este dispositivo)",
    "This device" to "Este dispositivo",
    "Another device" to "Otro dispositivo",
    "This device's name" to "Nombre de este dispositivo",
    "that device" to "ese dispositivo",
    "Remove {name}?" to "¿Quitar {name}?",
    "It stops getting new entries. What it already has stays on it until it is reset or Hoy is uninstalled there." to "Deja de recibir entradas nuevas. Lo que ya tiene queda ahí hasta que se restablezca o se desinstale Hoy en ese dispositivo.",
    "Removed {name}" to "Se quitó {name}",
    "Couldn't remove it. Try again." to "No se pudo quitar. Probá de nuevo.",
    "Your old device still has your journals. Lost or stolen?" to "Tu dispositivo anterior todavía tiene tus diarios. ¿Se perdió o te lo robaron?",
    "Or type this code there" to "O escribí este código ahí",
    "Picked. Tap again to clear" to "Elegida. Tocá de nuevo para sacarla",
    "Not picked" to "Sin elegir",
    "Your entries show here, newest first. They stay on your own devices: link your phone and computer with Show a link code, in the menu, and each one has the whole journal." to "Tus entradas aparecen acá, de la más nueva a la más vieja. Quedan en tus propios dispositivos: vinculá tu celu y tu compu con Mostrar un código para vincular, en el menú, y cada uno tiene el diario entero.",
    "no entry" to "sin entrada",
    "Passcode" to "Código",
    "That isn't the passcode." to "Ese no es el código.",
    "Open" to "Abrir",
    "Forgot it?" to "¿Te lo olvidaste?",
    "Quit Hoy from its tray icon, delete the file {file} in {dir}, and open Hoy again. Your journals stay." to "Cerrá Hoy desde su ícono en la bandeja, borrá el archivo {file} en {dir} y abrí Hoy de nuevo. Tus diarios quedan.",
    "Hoy can remind you each day at {time} to write a few lines." to "Hoy te puede recordar cada día a las {time} que escribas unas líneas.",
    "Change time" to "Cambiar la hora",
    "Lock is off" to "El bloqueo está apagado",
    "Turn the lock off" to "Apagar el bloqueo",
    "Use at least {n} characters." to "Usá al menos {n} caracteres.",
    "The two don't match." to "Los dos no coinciden.",
    "Lock is on" to "El bloqueo está prendido",
    "Set passcode" to "Poner el código",
    "Hoy asks for your passcode when it opens and after it has been in the tray for a minute." to "Hoy pide tu código al abrirse y después de estar un minuto en la bandeja.",
    "Hoy will ask for this passcode when it opens and after it has been in the tray for a minute." to "Hoy va a pedir este código al abrirse y después de estar un minuto en la bandeja.",
    "Passcode again" to "El código otra vez",
    "It keeps other people at this computer out of Hoy. It doesn't encrypt Hoy's files." to "Evita que otras personas de esta compu entren a Hoy. No cifra los archivos de Hoy.",
    "Linked" to "Vinculado",
    "Your journals are on this phone now." to "Tus diarios ya están en este celu.",
    "Couldn't link" to "No se pudo vincular",
    "That link code wasn't found. Show a new one on your other device." to "No se encontró ese código para vincular. Mostrá uno nuevo en tu otro dispositivo.",
    "Saved “{name}” where you picked" to "Se guardó “{name}” donde elegiste",
    "Hoy keeps syncing from the tray and starts with the computer. Quit it from the tray icon; change this in Settings." to "Hoy sigue sincronizando desde la bandeja y arranca con la compu. Cerralo desde el ícono de la bandeja; podés cambiarlo en Ajustes.",
    "Saved “{name}” in {dir}" to "Se guardó “{name}” en {dir}",
    "That is a link code: type it with Enter a link code, on the first screen or in the menu." to "Eso es un código para vincular: escribilo con Escribir un código para vincular, en la primera pantalla o en el menú.",
    "That is an invite from another app. In Hoy, tap Enter a link code and type the code your other device shows." to "Esa es una invitación de otra app. En Hoy, tocá Escribir un código para vincular y escribí el código que muestra tu otro dispositivo.",
    "Book" to "Libro",
    "Pen" to "Lápiz",
    "Sun" to "Sol",
    "Moon" to "Luna",
    "Heart" to "Corazón",
    "Star" to "Estrella",
    "Leaf" to "Hoja",
    "Cloud" to "Nube",
    "Travel" to "Viajes",
    "Music" to "Música",
    "Idea" to "Idea",
    "Home" to "Casa",
    "Work" to "Trabajo",
    "Couldn't save the password. Try again." to "No se pudo guardar la contraseña. Probá de nuevo.",
)
