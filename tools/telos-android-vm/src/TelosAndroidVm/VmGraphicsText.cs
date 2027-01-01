using System.Globalization;

namespace Telos.AndroidVm;

internal enum VmGraphicsTextId
{
    BackendTitle, AutoMode, TwoDMode, VirglMode, VenusMode, FallbackNotice, ConfiguredDevice,
    NoActiveAccel, ProbeUnknown, ProbeVenus, ProbeGl, ProbeNoGl, Nodes, Detected, NotDetected, ProbeLog
}

internal static class VmGraphicsText
{
    private static readonly Dictionary<string, string[]> Messages = new(StringComparer.Ordinal)
    {
        ["en"] = new[]
        {
            "Requested GPU device",
            "Auto (VirtIO 2D for embedded VNC)",
            "VirtIO 2D (compatibility)",
            "VirGL OpenGL 3D (saved request; embedded stays 2D)",
            "Venus Vulkan 3D (saved request; embedded stays 2D)",
            "Saved GPU request {0} is preserved; this embedded VNC session selects {1} because a GL/EGL display is not configured.",
            "Configured GPU device: {0}; guest renderer not verified.",
            "No active CPU accelerator",
            "Could not confirm QEMU graphics help. Embedded VNC uses a 2D device; guest renderer is not verified.",
            "QEMU lists {0} and the Venus/blob/hostmem options. This is capability information, not a renderer test. Embedded VNC uses a 2D device.",
            "QEMU lists {0}; Venus options were not confirmed. This is capability information, not a renderer test. Embedded VNC uses a 2D device.",
            "QEMU did not list {0}. Embedded VNC uses a 2D device; guest renderer is not verified.",
            "Host render node: {0}; udmabuf: {1} (presence only, not verified usable).",
            "detected",
            "not detected",
            "Graphics capability check: {0}"
        },
        ["el"] = new[]
        {
            "Ζητούμενη συσκευή GPU",
            "Αυτόματα (VirtIO 2D για ενσωματωμένο VNC)",
            "VirtIO 2D (συμβατότητα)",
            "VirGL OpenGL 3D (αποθηκευμένο αίτημα· το ενσωματωμένο VNC παραμένει 2D)",
            "Venus Vulkan 3D (αποθηκευμένο αίτημα· το ενσωματωμένο VNC παραμένει 2D)",
            "Το αποθηκευμένο αίτημα GPU {0} διατηρείται· η ενσωματωμένη συνεδρία VNC επιλέγει {1}, επειδή δεν έχει ρυθμιστεί οθόνη GL/EGL.",
            "Ρυθμισμένη συσκευή GPU: {0}· ο μηχανισμός απόδοσης του επισκέπτη δεν έχει επαληθευτεί.",
            "Δεν υπάρχει ενεργός επιταχυντής CPU",
            "Δεν επιβεβαιώθηκε η βοήθεια γραφικών QEMU. Το ενσωματωμένο VNC χρησιμοποιεί συσκευή 2D· ο μηχανισμός απόδοσης του επισκέπτη δεν έχει επαληθευτεί.",
            "Το QEMU εμφανίζει {0} και τις επιλογές Venus/blob/hostmem. Πρόκειται για πληροφορίες δυνατοτήτων, όχι δοκιμή απόδοσης γραφικών. Το ενσωματωμένο VNC χρησιμοποιεί συσκευή 2D.",
            "Το QEMU εμφανίζει {0}· οι επιλογές Venus δεν επιβεβαιώθηκαν. Πρόκειται για πληροφορίες δυνατοτήτων, όχι δοκιμή απόδοσης γραφικών. Το ενσωματωμένο VNC χρησιμοποιεί συσκευή 2D.",
            "Το QEMU δεν εμφάνισε {0}. Το ενσωματωμένο VNC χρησιμοποιεί συσκευή 2D· ο μηχανισμός απόδοσης του επισκέπτη δεν έχει επαληθευτεί.",
            "Κόμβος απόδοσης του κεντρικού υπολογιστή: {0}· udmabuf: {1} (μόνο παρουσία, όχι επαλήθευση λειτουργίας).",
            "εντοπίστηκε",
            "δεν εντοπίστηκε",
            "Έλεγχος δυνατοτήτων γραφικών: {0}"
        },
        ["de"] = new[]
        {
            "Angefordertes GPU-Gerät",
            "Auto (VirtIO 2D für integriertes VNC)",
            "VirtIO 2D (Kompatibilität)",
            "VirGL OpenGL 3D (gespeicherte Anforderung; integriertes VNC bleibt 2D)",
            "Venus Vulkan 3D (gespeicherte Anforderung; integriertes VNC bleibt 2D)",
            "Die gespeicherte GPU-Anforderung {0} bleibt erhalten; diese integrierte VNC-Sitzung wählt {1}, da keine GL/EGL-Anzeige konfiguriert ist.",
            "Konfiguriertes GPU-Gerät: {0}; Gast-Renderer nicht überprüft.",
            "Kein aktiver CPU-Beschleuniger",
            "QEMU-Grafikhilfe konnte nicht bestätigt werden. Integriertes VNC nutzt ein 2D-Gerät; der Gast-Renderer ist nicht überprüft.",
            "QEMU listet {0} und die Optionen Venus/blob/hostmem. Das sind Fähigkeitsinformationen, kein Renderertest. Integriertes VNC nutzt ein 2D-Gerät.",
            "QEMU listet {0}; Venus-Optionen wurden nicht bestätigt. Das sind Fähigkeitsinformationen, kein Renderertest. Integriertes VNC nutzt ein 2D-Gerät.",
            "QEMU listet {0} nicht. Integriertes VNC nutzt ein 2D-Gerät; der Gast-Renderer ist nicht überprüft.",
            "Host-Renderknoten: {0}; udmabuf: {1} (nur Vorhandensein, keine Funktionsprüfung).",
            "erkannt",
            "nicht erkannt",
            "Grafikfähigkeitsprüfung: {0}"
        },
        ["fr"] = new[]
        {
            "Périphérique GPU demandé",
            "Auto (VirtIO 2D pour VNC intégré)",
            "VirtIO 2D (compatibilité)",
            "VirGL OpenGL 3D (demande enregistrée ; VNC intégré reste en 2D)",
            "Venus Vulkan 3D (demande enregistrée ; VNC intégré reste en 2D)",
            "La demande GPU {0} est conservée ; cette session VNC intégrée sélectionne {1} car aucun affichage GL/EGL n’est configuré.",
            "Périphérique GPU configuré : {0} ; moteur de rendu de l’invité non vérifié.",
            "Aucun accélérateur CPU actif",
            "Impossible de confirmer l’aide graphique de QEMU. VNC intégré utilise un périphérique 2D ; moteur de rendu de l’invité non vérifié.",
            "QEMU répertorie {0} et les options Venus/blob/hostmem. Il s’agit d’informations de capacité, pas d’un test de rendu. VNC intégré utilise un périphérique 2D.",
            "QEMU répertorie {0} ; options Venus non confirmées. Il s’agit d’informations de capacité, pas d’un test de rendu. VNC intégré utilise un périphérique 2D.",
            "QEMU ne répertorie pas {0}. VNC intégré utilise un périphérique 2D ; moteur de rendu de l’invité non vérifié.",
            "Nœud de rendu hôte : {0} ; udmabuf : {1} (présence uniquement, fonctionnement non vérifié).",
            "détecté",
            "non détecté",
            "Vérification des capacités graphiques : {0}"
        },
        ["es"] = new[]
        {
            "Dispositivo GPU solicitado",
            "Auto (VirtIO 2D para VNC integrado)",
            "VirtIO 2D (compatibilidad)",
            "VirGL OpenGL 3D (solicitud guardada; VNC integrado sigue en 2D)",
            "Venus Vulkan 3D (solicitud guardada; VNC integrado sigue en 2D)",
            "Se conserva la solicitud GPU {0}; esta sesión VNC integrada selecciona {1} porque no hay una pantalla GL/EGL configurada.",
            "Dispositivo GPU configurado: {0}; motor de renderizado del invitado sin verificar.",
            "No hay acelerador de CPU activo",
            "No se pudo confirmar la ayuda gráfica de QEMU. VNC integrado utiliza un dispositivo 2D; motor de renderizado del invitado sin verificar.",
            "QEMU enumera {0} y las opciones Venus/blob/hostmem. Es información de capacidades, no una prueba de renderizado. VNC integrado utiliza un dispositivo 2D.",
            "QEMU enumera {0}; las opciones Venus no se confirmaron. Es información de capacidades, no una prueba de renderizado. VNC integrado utiliza un dispositivo 2D.",
            "QEMU no enumeró {0}. VNC integrado utiliza un dispositivo 2D; motor de renderizado del invitado sin verificar.",
            "Nodo de renderizado del anfitrión: {0}; udmabuf: {1} (solo presencia, uso sin verificar).",
            "detectado",
            "no detectado",
            "Comprobación de capacidades gráficas: {0}"
        },
        ["it"] = new[]
        {
            "Dispositivo GPU richiesto",
            "Auto (VirtIO 2D per VNC integrato)",
            "VirtIO 2D (compatibilità)",
            "VirGL OpenGL 3D (richiesta salvata; VNC integrato resta 2D)",
            "Venus Vulkan 3D (richiesta salvata; VNC integrato resta 2D)",
            "La richiesta GPU {0} viene conservata; questa sessione VNC integrata seleziona {1} perché non è configurato un display GL/EGL.",
            "Dispositivo GPU configurato: {0}; motore di rendering del guest non verificato.",
            "Nessun acceleratore CPU attivo",
            "Impossibile confermare la guida grafica di QEMU. VNC integrato usa un dispositivo 2D; motore di rendering del guest non verificato.",
            "QEMU elenca {0} e le opzioni Venus/blob/hostmem. Sono informazioni sulle capacità, non un test di rendering. VNC integrato usa un dispositivo 2D.",
            "QEMU elenca {0}; opzioni Venus non confermate. Sono informazioni sulle capacità, non un test di rendering. VNC integrato usa un dispositivo 2D.",
            "QEMU non ha elencato {0}. VNC integrato usa un dispositivo 2D; motore di rendering del guest non verificato.",
            "Nodo di rendering host: {0}; udmabuf: {1} (solo presenza, funzionamento non verificato).",
            "rilevato",
            "non rilevato",
            "Verifica delle capacità grafiche: {0}"
        },
        ["pt"] = new[]
        {
            "Dispositivo GPU solicitado",
            "Auto (VirtIO 2D para VNC integrado)",
            "VirtIO 2D (compatibilidade)",
            "VirGL OpenGL 3D (solicitação salva; VNC integrado permanece 2D)",
            "Venus Vulkan 3D (solicitação salva; VNC integrado permanece 2D)",
            "A solicitação GPU {0} é preservada; esta sessão VNC integrada seleciona {1} porque não há uma tela GL/EGL configurada.",
            "Dispositivo GPU configurado: {0}; mecanismo de renderização do convidado não verificado.",
            "Nenhum acelerador de CPU ativo",
            "Não foi possível confirmar a ajuda gráfica do QEMU. VNC integrado usa um dispositivo 2D; mecanismo de renderização do convidado não verificado.",
            "O QEMU lista {0} e as opções Venus/blob/hostmem. São informações de capacidades, não um teste de renderização. VNC integrado usa um dispositivo 2D.",
            "O QEMU lista {0}; opções Venus não confirmadas. São informações de capacidades, não um teste de renderização. VNC integrado usa um dispositivo 2D.",
            "O QEMU não listou {0}. VNC integrado usa um dispositivo 2D; mecanismo de renderização do convidado não verificado.",
            "Nó de renderização do host: {0}; udmabuf: {1} (somente presença, funcionamento não verificado).",
            "detectado",
            "não detectado",
            "Verificação de capacidades gráficas: {0}"
        },
        ["ru"] = new[]
        {
            "Запрошенное устройство GPU",
            "Авто (VirtIO 2D для встроенного VNC)",
            "VirtIO 2D (совместимость)",
            "VirGL OpenGL 3D (запрос сохранён; встроенный VNC остаётся 2D)",
            "Venus Vulkan 3D (запрос сохранён; встроенный VNC остаётся 2D)",
            "Сохранённый запрос GPU {0} остаётся в настройках; встроенный сеанс VNC выбирает {1}, поскольку дисплей GL/EGL не настроен.",
            "Настроенное устройство GPU: {0}; рендерер гостевой системы не проверен.",
            "Нет активного ускорителя CPU",
            "Не удалось подтвердить справку о графике QEMU. Встроенный VNC использует 2D-устройство; рендерер гостевой системы не проверен.",
            "QEMU перечисляет {0} и параметры Venus/blob/hostmem. Это информация о возможностях, а не проверка рендеринга. Встроенный VNC использует 2D-устройство.",
            "QEMU перечисляет {0}; параметры Venus не подтверждены. Это информация о возможностях, а не проверка рендеринга. Встроенный VNC использует 2D-устройство.",
            "QEMU не перечислил {0}. Встроенный VNC использует 2D-устройство; рендерер гостевой системы не проверен.",
            "Узел рендеринга хоста: {0}; udmabuf: {1} (только наличие, работоспособность не проверена).",
            "обнаружен",
            "не обнаружен",
            "Проверка графических возможностей: {0}"
        },
        ["tr"] = new[]
        {
            "İstenen GPU aygıtı",
            "Otomatik (yerleşik VNC için VirtIO 2D)",
            "VirtIO 2D (uyumluluk)",
            "VirGL OpenGL 3D (kaydedilen istek; yerleşik VNC 2D kalır)",
            "Venus Vulkan 3D (kaydedilen istek; yerleşik VNC 2D kalır)",
            "Kaydedilen {0} GPU isteği korunur; GL/EGL ekranı yapılandırılmadığı için bu yerleşik VNC oturumu {1} seçer.",
            "Yapılandırılan GPU aygıtı: {0}; konuk görüntü oluşturucusu doğrulanmadı.",
            "Etkin CPU hızlandırıcısı yok",
            "QEMU grafik yardımı doğrulanamadı. Yerleşik VNC 2D aygıt kullanır; konuk görüntü oluşturucusu doğrulanmadı.",
            "QEMU {0} ve Venus/blob/hostmem seçeneklerini listeliyor. Bunlar yetenek bilgileridir, görüntü oluşturucu testi değildir. Yerleşik VNC 2D aygıt kullanır.",
            "QEMU {0} aygıtını listeliyor; Venus seçenekleri doğrulanmadı. Bunlar yetenek bilgileridir, görüntü oluşturucu testi değildir. Yerleşik VNC 2D aygıt kullanır.",
            "QEMU {0} aygıtını listelemedi. Yerleşik VNC 2D aygıt kullanır; konuk görüntü oluşturucusu doğrulanmadı.",
            "Ana bilgisayar görüntü oluşturma düğümü: {0}; udmabuf: {1} (yalnızca varlık, kullanılabilirlik doğrulanmadı).",
            "algılandı",
            "algılanmadı",
            "Grafik yetenek kontrolü: {0}"
        },
        ["nl"] = new[]
        {
            "Aangevraagd GPU-apparaat",
            "Auto (VirtIO 2D voor ingebouwde VNC)",
            "VirtIO 2D (compatibiliteit)",
            "VirGL OpenGL 3D (aanvraag opgeslagen; ingebouwde VNC blijft 2D)",
            "Venus Vulkan 3D (aanvraag opgeslagen; ingebouwde VNC blijft 2D)",
            "De opgeslagen GPU-aanvraag {0} blijft behouden; deze ingebouwde VNC-sessie kiest {1} omdat geen GL/EGL-scherm is geconfigureerd.",
            "Geconfigureerd GPU-apparaat: {0}; renderer van de gast niet geverifieerd.",
            "Geen actieve CPU-versneller",
            "QEMU-grafische hulp kon niet worden bevestigd. Ingebouwde VNC gebruikt een 2D-apparaat; renderer van de gast niet geverifieerd.",
            "QEMU vermeldt {0} en de opties Venus/blob/hostmem. Dit is informatie over mogelijkheden, geen renderertest. Ingebouwde VNC gebruikt een 2D-apparaat.",
            "QEMU vermeldt {0}; Venus-opties zijn niet bevestigd. Dit is informatie over mogelijkheden, geen renderertest. Ingebouwde VNC gebruikt een 2D-apparaat.",
            "QEMU vermeldt {0} niet. Ingebouwde VNC gebruikt een 2D-apparaat; renderer van de gast niet geverifieerd.",
            "Renderknooppunt host: {0}; udmabuf: {1} (alleen aanwezigheid, bruikbaarheid niet geverifieerd).",
            "gedetecteerd",
            "niet gedetecteerd",
            "Controle grafische mogelijkheden: {0}"
        }
    };

    internal static string T(VmGraphicsTextId id, params object[] args) =>
        string.Format(CultureInfo.GetCultureInfo(Localization.CurrentCode),
            Messages.TryGetValue(Localization.CurrentCode, out var values) ? values[(int)id] : Messages["en"][(int)id], args);

    internal static IReadOnlyDictionary<string, string[]> Catalog => Messages;
}
