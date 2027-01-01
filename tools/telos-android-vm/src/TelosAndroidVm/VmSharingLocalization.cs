namespace Telos.AndroidVm;

/// <summary>Data-sharing consent text, complete for every concrete supported host language.</summary>
internal static class VmSharingLocalization
{
    private static readonly string[] Languages = ["en", "el", "de", "fr", "es", "it", "pt", "ru", "tr", "nl"];
    private static readonly Dictionary<string, string[]> Entries = new(StringComparer.Ordinal)
    {
        ["p5_fast"] = [
            "Share dedicated FastShare folder read/write by 9p (Linux/macOS, restart required)",
            "Κοινή χρήση του φακέλου FastShare για ανάγνωση/εγγραφή μέσω 9p (Linux/macOS, απαιτείται επανεκκίνηση)",
            "Dedizierten Ordner FastShare per 9p lesend und schreibend freigeben (Linux/macOS, Neustart erforderlich)",
            "Partager le dossier dédié FastShare en lecture/écriture via 9p (Linux/macOS, redémarrage requis)",
            "Compartir la carpeta exclusiva FastShare en lectura/escritura mediante 9p (Linux/macOS, requiere reinicio)",
            "Condividi la cartella dedicata FastShare in lettura/scrittura tramite 9p (Linux/macOS, riavvio richiesto)",
            "Compartilhar a pasta dedicada FastShare para leitura e gravação via 9p (Linux/macOS, reinicialização necessária)",
            "Открыть доступ на чтение и запись к выделенной папке FastShare через 9p (Linux/macOS, нужен перезапуск)",
            "FastShare klasörünü 9p üzerinden okumaya/yazmaya aç (Linux/macOS, yeniden başlatma gerekli)",
            "De aparte map FastShare via 9p delen voor lezen en schrijven (Linux/macOS, herstart vereist)"
        ],
        ["p5_notif"] = [
            "Allow Android notification summaries in host OS toasts",
            "Να εμφανίζονται συνόψεις ειδοποιήσεων Android στο λειτουργικό του υπολογιστή",
            "Android-Benachrichtigungszusammenfassungen im Host-Betriebssystem anzeigen",
            "Autoriser les résumés de notifications Android dans les notifications de l’hôte",
            "Permitir resúmenes de notificaciones Android en los avisos del sistema anfitrión",
            "Consenti i riepiloghi delle notifiche Android negli avvisi del sistema host",
            "Permitir resumos de notificações Android nos avisos do sistema anfitrião",
            "Разрешить краткие уведомления Android в ОС хоста",
            "Android bildirim özetlerinin ana sistem bildirimlerinde gösterilmesine izin ver",
            "Samenvattingen van Android-meldingen in het hostsysteem toestaan"
        ],
        ["p5_manual"] = [
            "Allow manual host clipboard typing in Android",
            "Να επιτρέπεται η χειροκίνητη πληκτρολόγηση του πρόχειρου του υπολογιστή στο Android",
            "Manuelle Eingabe der Host-Zwischenablage in Android erlauben",
            "Autoriser la saisie manuelle du presse-papiers de l’hôte dans Android",
            "Permitir escribir manualmente el portapapeles del anfitrión en Android",
            "Consenti la digitazione manuale degli appunti dell’host in Android",
            "Permitir digitação manual da área de transferência do anfitrião no Android",
            "Разрешить ручной ввод текста из буфера обмена хоста в Android",
            "Ana sistem panosunun Android'e elle yazılmasına izin ver",
            "Handmatig typen van het hostklembord in Android toestaan"
        ],
        ["p5_bridge"] = [
            "Allow automatic ToAndroid / FromAndroid file copies (restart to enable)",
            "Να επιτρέπεται η αυτόματη αντιγραφή αρχείων ToAndroid / FromAndroid (επανεκκίνηση για ενεργοποίηση)",
            "Automatisches Kopieren von Dateien in ToAndroid / FromAndroid erlauben (Aktivierung nach Neustart)",
            "Autoriser la copie automatique des fichiers ToAndroid / FromAndroid (redémarrer pour activer)",
            "Permitir la copia automática de archivos ToAndroid / FromAndroid (reiniciar para activar)",
            "Consenti la copia automatica dei file ToAndroid / FromAndroid (riavviare per attivare)",
            "Permitir cópia automática de arquivos ToAndroid / FromAndroid (reiniciar para ativar)",
            "Разрешить автоматическое копирование файлов ToAndroid / FromAndroid (для включения перезапустите ВМ)",
            "ToAndroid / FromAndroid dosyalarının otomatik kopyalanmasına izin ver (etkinleştirmek için yeniden başlat)",
            "Automatisch bestanden kopiëren via ToAndroid / FromAndroid toestaan (herstart om te activeren)"
        ],
        ["p5_warning"] = [
            "Host OS may retain notifications and copied clipboard text; automatic clipboard reception is limited to 4 KiB per item and 20 in-memory history items. Auto file sharing copies existing and new files (64 MiB per file, 512 MiB / 128 files per session), never installs APKs, and never overwrites existing files. 9p shares only FastShare. These automatic features pause in Incognito.",
            "Το λειτουργικό του υπολογιστή μπορεί να διατηρήσει ειδοποιήσεις και αντιγραμμένο κείμενο. Η αυτόματη λήψη πρόχειρου περιορίζεται σε 4 KiB ανά στοιχείο και 20 στοιχεία ιστορικού στη μνήμη. Η αυτόματη κοινή χρήση αντιγράφει υπάρχοντα και νέα αρχεία (64 MiB ανά αρχείο, 512 MiB / 128 αρχεία ανά συνεδρία), δεν εγκαθιστά APK και δεν αντικαθιστά υπάρχοντα αρχεία. Το 9p μοιράζεται μόνο τον FastShare. Οι αυτόματες λειτουργίες παύουν στην ανώνυμη λειτουργία.",
            "Das Host-Betriebssystem kann Meldungen und kopierte Zwischenablagetexte speichern. Der automatische Zwischenablageempfang ist auf 4 KiB pro Eintrag und 20 Einträge im Arbeitsspeicher begrenzt. Die automatische Freigabe kopiert vorhandene und neue Dateien (64 MiB pro Datei, 512 MiB / 128 Dateien pro Sitzung), installiert keine APKs und überschreibt keine vorhandenen Dateien. 9p gibt nur FastShare frei. Im Inkognito-Modus werden diese Funktionen angehalten.",
            "Le système hôte peut conserver les notifications et le texte copié. La réception automatique du presse-papiers est limitée à 4 Kio par élément et 20 éléments en mémoire. Le partage automatique copie les fichiers existants et nouveaux (64 Mio par fichier, 512 Mio / 128 fichiers par session), n'installe aucun APK et n'écrase aucun fichier existant. 9p ne partage que FastShare. Ces fonctions automatiques sont suspendues en mode incognito.",
            "El sistema anfitrión puede conservar notificaciones y el texto copiado. La recepción automática del portapapeles se limita a 4 KiB por elemento y 20 elementos del historial en memoria. El uso compartido automático copia archivos existentes y nuevos (64 MiB por archivo, 512 MiB / 128 archivos por sesión), nunca instala APK ni sobrescribe archivos existentes. 9p comparte solo FastShare. Estas funciones se pausan en modo incógnito.",
            "Il sistema host può conservare notifiche e testo copiato. La ricezione automatica degli appunti è limitata a 4 KiB per elemento e 20 elementi della cronologia in memoria. La condivisione automatica copia file esistenti e nuovi (64 MiB per file, 512 MiB / 128 file per sessione), non installa APK e non sovrascrive i file esistenti. 9p condivide solo FastShare. Queste funzioni automatiche si sospendono in modalità incognito.",
            "O sistema anfitrião pode reter notificações e texto copiado. A recepção automática da área de transferência limita-se a 4 KiB por item e 20 itens do histórico em memória. O compartilhamento automático copia arquivos existentes e novos (64 MiB por arquivo, 512 MiB / 128 arquivos por sessão), nunca instala APKs nem sobrescreve arquivos existentes. O 9p compartilha apenas FastShare. Esses recursos ficam suspensos no modo incógnito.",
            "ОС хоста может сохранять уведомления и скопированный текст. Автоматический приём буфера обмена ограничен 4 КиБ на элемент и 20 элементами истории в памяти. Автоматический обмен копирует имеющиеся и новые файлы (64 МиБ на файл, 512 МиБ / 128 файлов за сеанс), не устанавливает APK и не перезаписывает существующие файлы. 9p открывает только FastShare. В режиме инкогнито эти автоматические функции приостанавливаются.",
            "Ana sistem bildirimleri ve kopyalanan pano metnini saklayabilir. Otomatik pano alımı öğe başına 4 KiB ve bellekte 20 geçmiş öğesiyle sınırlıdır. Otomatik dosya paylaşımı mevcut ve yeni dosyaları kopyalar (dosya başına 64 MiB, oturum başına 512 MiB / 128 dosya); APK kurmaz ve mevcut dosyaların üzerine yazmaz. 9p yalnızca FastShare'i paylaşır. Bu otomatik özellikler gizli modda duraklatılır.",
            "Het hostsysteem kan meldingen en gekopieerde tekst bewaren. Automatische klembordontvangst is beperkt tot 4 KiB per item en 20 geschiedenisitems in het geheugen. Automatisch delen kopieert bestaande en nieuwe bestanden (64 MiB per bestand, 512 MiB / 128 bestanden per sessie), installeert nooit APK's en overschrijft geen bestaande bestanden. 9p deelt alleen FastShare. Deze automatische functies pauzeren in de incognitomodus."
        ],
        ["p5_type_btn"] = [
            "Type Host Clipboard",
            "Πληκτρολόγηση πρόχειρου υπολογιστή",
            "Host-Zwischenablage eingeben",
            "Saisir le presse-papiers de l’hôte",
            "Escribir portapapeles del anfitrión",
            "Digita gli appunti dell’host",
            "Digitar área de transferência do anfitrião",
            "Ввести буфер обмена хоста",
            "Ana sistem panosunu yaz",
            "Hostklembord typen"
        ],
        ["p5_receive"] = [
            "Allow automatic Android clipboard to host clipboard and in-memory history",
            "Να επιτρέπεται η αυτόματη λήψη πρόχειρου Android στο πρόχειρο του υπολογιστή και στο ιστορικό μνήμης",
            "Automatische Übernahme der Android-Zwischenablage in die Host-Zwischenablage und den Speicherverlauf erlauben",
            "Autoriser la réception automatique du presse-papiers Android dans celui de l’hôte et l’historique en mémoire",
            "Permitir recibir automáticamente el portapapeles Android en el del anfitrión y en el historial en memoria",
            "Consenti la ricezione automatica degli appunti Android negli appunti dell’host e nella cronologia in memoria",
            "Permitir recepção automática da área de transferência Android na do anfitrião e no histórico em memória",
            "Разрешить автоматический приём буфера обмена Android в буфер хоста и историю в памяти",
            "Android panosunun ana sistem panosuna ve bellek içi geçmişe otomatik alınmasına izin ver",
            "Automatisch het Android-klembord naar het hostklembord en de geschiedenis in het geheugen overnemen"
        ],
        ["p5_review_notif"] = [
            "notifications",
            "ειδοποιήσεις",
            "Benachrichtigungen",
            "notifications",
            "notificaciones",
            "notifiche",
            "notificações",
            "уведомления",
            "bildirimler",
            "meldingen"
        ],
        ["p5_review_manual"] = [
            "manual clipboard typing",
            "χειροκίνητη πληκτρολόγηση πρόχειρου",
            "manuelle Zwischenablageeingabe",
            "saisie manuelle du presse-papiers",
            "escritura manual del portapapeles",
            "digitazione manuale degli appunti",
            "digitação manual da área de transferência",
            "ручной ввод буфера обмена",
            "elle pano yazma",
            "handmatige klembordinvoer"
        ],
        ["p5_review_receive"] = [
            "Android clipboard reception",
            "λήψη πρόχειρου Android",
            "Empfang der Android-Zwischenablage",
            "réception du presse-papiers Android",
            "recepción del portapapeles Android",
            "ricezione degli appunti Android",
            "recepção da área de transferência Android",
            "приём буфера обмена Android",
            "Android panosu alımı",
            "ontvangst van het Android-klembord"
        ],
        ["p5_review_fast"] = [
            "9p folder",
            "φάκελος 9p",
            "9p-Ordner",
            "dossier 9p",
            "carpeta 9p",
            "cartella 9p",
            "pasta 9p",
            "папка 9p",
            "9p klasörü",
            "9p-map"
        ],
        ["p5_review_bridge"] = [
            "automatic file bridge",
            "αυτόματη μεταφορά αρχείων",
            "automatische Dateibrücke",
            "transfert automatique de fichiers",
            "transferencia automática de archivos",
            "trasferimento automatico di file",
            "transferência automática de arquivos",
            "автоматический обмен файлами",
            "otomatik dosya aktarımı",
            "automatische bestandsoverdracht"
        ],
        ["p5_review_none"] = [
            "Choose each data-sharing feature explicitly; automatic transfer is off until confirmed.",
            "Επιλέξτε ρητά κάθε λειτουργία κοινής χρήσης δεδομένων. Η αυτόματη μεταφορά παραμένει ανενεργή μέχρι την επιβεβαίωση.",
            "Wählen Sie jede Freigabefunktion ausdrücklich aus. Automatische Übertragungen bleiben bis zur Bestätigung deaktiviert.",
            "Choisissez explicitement chaque fonction de partage. Le transfert automatique reste désactivé jusqu’à confirmation.",
            "Elija explícitamente cada función de uso compartido. La transferencia automática permanece desactivada hasta confirmarla.",
            "Scegli esplicitamente ciascuna funzione di condivisione. Il trasferimento automatico resta disattivato fino alla conferma.",
            "Escolha explicitamente cada função de compartilhamento. A transferência automática fica desativada até a confirmação.",
            "Выберите каждую функцию обмена данными явно. До подтверждения автоматическая передача отключена.",
            "Her veri paylaşımı özelliğini açıkça seçin. Onaylanana kadar otomatik aktarım kapalıdır.",
            "Kies elke functie voor gegevensdeling uitdrukkelijk. Automatische overdracht blijft uitgeschakeld tot bevestiging."
        ],
        ["p5_review_legacy"] = [
            "Review previous preferences (not active without confirmation): {0}. Check only the features you want to allow.",
            "Επανεξετάστε τις προηγούμενες προτιμήσεις (ανενεργές χωρίς επιβεβαίωση): {0}. Επιλέξτε μόνο τις λειτουργίες που θέλετε να επιτρέψετε.",
            "Prüfen Sie frühere Einstellungen (ohne Bestätigung inaktiv): {0}. Aktivieren Sie nur die gewünschten Funktionen.",
            "Vérifiez les anciennes préférences (inactives sans confirmation) : {0}. Cochez uniquement les fonctions à autoriser.",
            "Revise las preferencias anteriores (inactivas sin confirmación): {0}. Marque solo las funciones que desea permitir.",
            "Controlla le preferenze precedenti (inattive senza conferma): {0}. Seleziona solo le funzioni che vuoi consentire.",
            "Revise as preferências anteriores (inativas sem confirmação): {0}. Marque somente as funções que deseja permitir.",
            "Проверьте прежние настройки (неактивны без подтверждения): {0}. Отметьте только те функции, которые хотите разрешить.",
            "Önceki tercihleri gözden geçirin (onay olmadan etkin değildir): {0}. Yalnızca izin vermek istediğiniz özellikleri işaretleyin.",
            "Controleer eerdere voorkeuren (niet actief zonder bevestiging): {0}. Vink alleen de functies aan die u wilt toestaan."
        ],
        ["p5_drop_stopped"] = [
            "VM stopped. Start it and drop the file again, or explicitly enable automatic sharing in Studio. Source retained.",
            "Η VM είναι σταματημένη. Εκκινήστε την και σύρετε ξανά το αρχείο ή ενεργοποιήστε ρητά την αυτόματη κοινή χρήση στο Studio. Το αρχικό αρχείο διατηρήθηκε.",
            "Die VM ist angehalten. Starten Sie sie und ziehen Sie die Datei erneut hinein oder aktivieren Sie die automatische Freigabe ausdrücklich im Studio. Die Quelldatei bleibt erhalten.",
            "La VM est arrêtée. Démarrez-la et déposez à nouveau le fichier, ou activez explicitement le partage automatique dans Studio. Le fichier source est conservé.",
            "La VM está detenida. Iníciela y vuelva a arrastrar el archivo, o active explícitamente el uso compartido automático en Studio. Se conserva el original.",
            "La VM è arrestata. Avviala e trascina di nuovo il file, oppure abilita esplicitamente la condivisione automatica in Studio. Il file originale è conservato.",
            "A VM está parada. Inicie-a e arraste o arquivo novamente, ou ative explicitamente o compartilhamento automático no Studio. O arquivo original foi mantido.",
            "ВМ остановлена. Запустите её и перетащите файл снова либо явно включите автоматический обмен в Studio. Исходный файл сохранён.",
            "VM durduruldu. Başlatıp dosyayı yeniden sürükleyin veya Studio'da otomatik paylaşımı açıkça etkinleştirin. Kaynak korundu.",
            "De VM is gestopt. Start deze en sleep het bestand opnieuw, of schakel automatisch delen uitdrukkelijk in Studio in. Het bronbestand is behouden."
        ],
        ["p5_unsafe_limit"] = [
            "File is unsafe or exceeds the 64 MiB automatic transfer limit; source retained.",
            "Το αρχείο δεν είναι ασφαλές ή υπερβαίνει το όριο αυτόματης μεταφοράς των 64 MiB. Το αρχικό αρχείο διατηρήθηκε.",
            "Die Datei ist unsicher oder überschreitet das Limit von 64 MiB für automatische Übertragungen. Die Quelldatei bleibt erhalten.",
            "Le fichier est dangereux ou dépasse la limite de transfert automatique de 64 Mio. Le fichier source est conservé.",
            "El archivo no es seguro o supera el límite de transferencia automática de 64 MiB. Se conserva el original.",
            "Il file non è sicuro o supera il limite di trasferimento automatico di 64 MiB. L'originale è conservato.",
            "O arquivo é inseguro ou excede o limite de transferência automática de 64 MiB. O original foi mantido.",
            "Файл небезопасен или превышает ограничение автоматической передачи в 64 МиБ. Исходный файл сохранён.",
            "Dosya güvenli değil veya 64 MiB otomatik aktarım sınırını aşıyor. Kaynak korundu.",
            "Het bestand is onveilig of groter dan de limiet van 64 MiB voor automatische overdracht. Het bronbestand is behouden."
        ],
        ["p5_unsafe_dir"] = [
            "Unsafe shared directory.",
            "Μη ασφαλής κοινόχρηστος φάκελος.",
            "Unsicheres Freigabeverzeichnis.",
            "Dossier partagé non sécurisé.",
            "Carpeta compartida no segura.",
            "Cartella condivisa non sicura.",
            "Pasta compartilhada insegura.",
            "Небезопасная общая папка.",
            "Güvenli olmayan paylaşılan klasör.",
            "Onveilige gedeelde map."
        ],
        ["p5_queue_copy"] = [
            "File queued for copying only after boot. APK installation remains an explicit action.",
            "Το αρχείο μπήκε στην ουρά μόνο για αντιγραφή μετά την εκκίνηση. Η εγκατάσταση APK απαιτεί ρητή ενέργεια.",
            "Die Datei wurde nur zum Kopieren nach dem Start vorgemerkt. Die APK-Installation bleibt eine ausdrückliche Aktion.",
            "Fichier mis en attente pour copie après démarrage uniquement. L’installation d’un APK reste une action explicite.",
            "Archivo en cola solo para copiar después del arranque. La instalación de APK requiere una acción explícita.",
            "File in coda solo per la copia dopo l’avvio. L’installazione APK resta un’azione esplicita.",
            "Arquivo na fila apenas para cópia após a inicialização. A instalação de APK continua sendo uma ação explícita.",
            "Файл поставлен в очередь только для копирования после запуска. Установка APK требует отдельного действия.",
            "Dosya yalnızca açılıştan sonra kopyalanmak üzere sıraya alındı. APK kurulumu açık bir işlem gerektirir.",
            "Bestand in de wachtrij uitsluitend om na het opstarten te kopiëren. APK-installatie blijft een uitdrukkelijke handeling."
        ],
        ["p5_queue_fail"] = [
            "Could not queue file without overwriting existing data. Source retained.",
            "Δεν ήταν δυνατή η προσθήκη του αρχείου στην ουρά χωρίς αντικατάσταση υπαρχόντων δεδομένων. Το αρχικό αρχείο διατηρήθηκε.",
            "Die Datei konnte nicht ohne Überschreiben vorhandener Daten vorgemerkt werden. Die Quelldatei bleibt erhalten.",
            "Impossible de mettre le fichier en attente sans écraser des données existantes. Le fichier source est conservé.",
            "No se pudo poner el archivo en cola sin sobrescribir datos existentes. Se conserva el original.",
            "Impossibile accodare il file senza sovrascrivere dati esistenti. L’originale è conservato.",
            "Não foi possível colocar o arquivo na fila sem sobrescrever dados existentes. O original foi mantido.",
            "Не удалось поставить файл в очередь без перезаписи существующих данных. Исходный файл сохранён.",
            "Mevcut verilerin üzerine yazmadan dosya sıraya alınamadı. Kaynak korundu.",
            "Bestand kon niet in de wachtrij worden gezet zonder bestaande gegevens te overschrijven. Het bronbestand is behouden."
        ],
        ["p5_stop_9p"] = [
            "Stop the VM before changing its 9p folder mount.",
            "Σταματήστε τη VM πριν αλλάξετε την προσάρτηση του φακέλου 9p.",
            "Halten Sie die VM an, bevor Sie die 9p-Ordnerfreigabe ändern.",
            "Arrêtez la VM avant de modifier le montage du dossier 9p.",
            "Detenga la VM antes de cambiar el montaje de la carpeta 9p.",
            "Arresta la VM prima di modificare il montaggio della cartella 9p.",
            "Pare a VM antes de alterar a montagem da pasta 9p.",
            "Остановите ВМ перед изменением подключения папки 9p.",
            "9p klasör bağlamasını değiştirmeden önce VM'yi durdurun.",
            "Stop de VM voordat u de 9p-mapkoppeling wijzigt."
        ],
        ["p5_stop_enable"] = [
            "Stop the VM before enabling automatic file copies; disabling takes effect now.",
            "Σταματήστε τη VM πριν ενεργοποιήσετε την αυτόματη αντιγραφή αρχείων. Η απενεργοποίηση ισχύει αμέσως.",
            "Halten Sie die VM an, bevor Sie automatische Dateikopien aktivieren. Deaktivieren wirkt sofort.",
            "Arrêtez la VM avant d’activer la copie automatique de fichiers. La désactivation prend effet immédiatement.",
            "Detenga la VM antes de activar la copia automática de archivos. La desactivación es inmediata.",
            "Arresta la VM prima di abilitare la copia automatica dei file. La disattivazione ha effetto immediato.",
            "Pare a VM antes de ativar a cópia automática de arquivos. A desativação é imediata.",
            "Остановите ВМ перед включением автоматического копирования. Отключение действует сразу.",
            "Otomatik dosya kopyalamayı etkinleştirmeden önce VM'yi durdurun. Devre dışı bırakma hemen geçerlidir.",
            "Stop de VM voordat u automatisch kopiëren inschakelt. Uitschakelen gaat direct in."
        ],
        ["p5_enable_manual"] = [
            "Enable manual clipboard typing in Studio first.",
            "Ενεργοποιήστε πρώτα τη χειροκίνητη πληκτρολόγηση πρόχειρου στο Studio.",
            "Aktivieren Sie zuerst die manuelle Zwischenablageeingabe im Studio.",
            "Activez d’abord la saisie manuelle du presse-papiers dans Studio.",
            "Active primero la escritura manual del portapapeles en Studio.",
            "Abilita prima la digitazione manuale degli appunti in Studio.",
            "Ative primeiro a digitação manual da área de transferência no Studio.",
            "Сначала разрешите ручной ввод буфера обмена в Studio.",
            "Önce Studio'da elle pano yazmayı etkinleştirin.",
            "Schakel eerst handmatige klembordinvoer in Studio in."
        ],
        ["p5_stop_incognito"] = [
            "Stop the VM before changing Incognito; mounted shares cannot be detached safely while running.",
            "Σταματήστε τη VM πριν αλλάξετε την ανώνυμη λειτουργία. Οι προσαρτημένοι κοινόχρηστοι φάκελοι δεν μπορούν να αποσυνδεθούν με ασφάλεια κατά τη λειτουργία.",
            "Halten Sie die VM an, bevor Sie den Inkognito-Modus ändern. Eingebundene Freigaben können im Betrieb nicht sicher getrennt werden.",
            "Arrêtez la VM avant de modifier le mode incognito. Les partages montés ne peuvent pas être détachés de façon sûre en cours d’exécution.",
            "Detenga la VM antes de cambiar el modo incógnito. Las carpetas montadas no pueden desmontarse de forma segura durante la ejecución.",
            "Arresta la VM prima di modificare la modalità incognito. Le condivisioni montate non possono essere scollegate in sicurezza durante l’esecuzione.",
            "Pare a VM antes de mudar o modo incógnito. Compartilhamentos montados não podem ser desmontados com segurança durante a execução.",
            "Остановите ВМ перед изменением режима инкогнито. Подключённые ресурсы нельзя безопасно отключить во время работы.",
            "Gizli modu değiştirmeden önce VM'yi durdurun. Bağlı paylaşımlar çalışırken güvenle ayrılamaz.",
            "Stop de VM voordat u de incognitomodus wijzigt. Gekoppelde gedeelde mappen kunnen tijdens het draaien niet veilig worden ontkoppeld."
        ],
        ["p5_downloaded"] = [
            "Downloaded {0} to {1}. Start the VM and use Install APK for explicit installation.",
            "Λήψη του {0} στο {1}. Εκκινήστε τη VM και χρησιμοποιήστε την Εγκατάσταση APK για ρητή εγκατάσταση.",
            "{0} nach {1} heruntergeladen. Starten Sie die VM und verwenden Sie APK installieren zur ausdrücklichen Installation.",
            "{0} téléchargé vers {1}. Démarrez la VM et utilisez Installer APK pour une installation explicite.",
            "{0} descargado en {1}. Inicie la VM y utilice Instalar APK para instalarlo explícitamente.",
            "{0} scaricato in {1}. Avvia la VM e usa Installa APK per un’installazione esplicita.",
            "{0} baixado em {1}. Inicie a VM e use Instalar APK para uma instalação explícita.",
            "{0} загружено в {1}. Запустите ВМ и выберите «Установить APK» для явной установки.",
            "{0}, {1} konumuna indirildi. VM'yi başlatın ve açık kurulum için APK Kur seçeneğini kullanın.",
            "{0} gedownload naar {1}. Start de VM en gebruik APK installeren voor uitdrukkelijke installatie."
        ],
        ["p5_pro_requested"] = [
            "Requested low-latency H.264 Pro stream (clipboard autosync disabled).",
            "Ζητήθηκε ροή H.264 Pro χαμηλής καθυστέρησης (ο αυτόματος συγχρονισμός πρόχειρου είναι απενεργοποιημένος).",
            "H.264-Pro-Stream mit geringer Latenz angefordert (automatische Zwischenablagesynchronisierung deaktiviert).",
            "Flux H.264 Pro à faible latence demandé (synchronisation automatique du presse-papiers désactivée).",
            "Se solicitó la transmisión H.264 Pro de baja latencia (sin sincronización automática del portapapeles).",
            "Richiesto stream H.264 Pro a bassa latenza (sincronizzazione automatica degli appunti disattivata).",
            "Solicitada transmissão H.264 Pro de baixa latência (sincronização automática da área de transferência desativada).",
            "Запрошен поток H.264 Pro с низкой задержкой (автосинхронизация буфера обмена отключена).",
            "Düşük gecikmeli H.264 Pro akışı istendi (otomatik pano eşitlemesi kapalı).",
            "H.264 Pro-stream met lage latentie aangevraagd (automatische klembordsynchronisatie uitgeschakeld)."
        ],
        ["p5_clip_empty"] = [
            "Clipboard is empty, unsupported or larger than 4 KiB.",
            "Το πρόχειρο είναι κενό, μη υποστηριζόμενο ή μεγαλύτερο από 4 KiB.",
            "Die Zwischenablage ist leer, wird nicht unterstützt oder ist größer als 4 KiB.",
            "Le presse-papiers est vide, non pris en charge ou dépasse 4 Kio.",
            "El portapapeles está vacío, no es compatible o supera 4 KiB.",
            "Gli appunti sono vuoti, non supportati o superano 4 KiB.",
            "A área de transferência está vazia, não é compatível ou supera 4 KiB.",
            "Буфер обмена пуст, не поддерживается или превышает 4 КиБ.",
            "Pano boş, desteklenmiyor veya 4 KiB'den büyük.",
            "Het klembord is leeg, wordt niet ondersteund of is groter dan 4 KiB."
        ],
        ["p5_type_unsupported"] = [
            "Cannot type this clipboard text faithfully (single-line supported ASCII, up to 4 KiB).",
            "Δεν είναι δυνατή η πιστή πληκτρολόγηση αυτού του κειμένου (υποστηριζόμενο ASCII μίας γραμμής, έως 4 KiB).",
            "Dieser Zwischenablagetext kann nicht unverändert eingegeben werden (unterstütztes einzeiliges ASCII, bis 4 KiB).",
            "Impossible de saisir fidèlement ce texte du presse-papiers (ASCII pris en charge sur une ligne, jusqu’à 4 Kio).",
            "No se puede escribir fielmente este texto del portapapeles (ASCII compatible de una sola línea, hasta 4 KiB).",
            "Impossibile digitare fedelmente questo testo degli appunti (ASCII supportato su una riga, fino a 4 KiB).",
            "Não é possível digitar fielmente este texto da área de transferência (ASCII compatível de uma linha, até 4 KiB).",
            "Невозможно точно ввести этот текст из буфера обмена (поддерживаемый однострочный ASCII, до 4 КиБ).",
            "Bu pano metni olduğu gibi yazılamıyor (desteklenen tek satırlı ASCII, en fazla 4 KiB).",
            "Deze klembordtekst kan niet ongewijzigd worden getypt (ondersteunde ASCII op één regel, maximaal 4 KiB)."
        ],
        ["p5_type_ok"] = [
            "Android confirmed the text input command.",
            "Το Android επιβεβαίωσε την εντολή εισαγωγής κειμένου.",
            "Android hat den Texteingabebefehl bestätigt.",
            "Android a confirmé la commande de saisie de texte.",
            "Android confirmó el comando de entrada de texto.",
            "Android ha confermato il comando di inserimento del testo.",
            "O Android confirmou o comando de entrada de texto.",
            "Android подтвердил команду ввода текста.",
            "Android metin girişi komutunu onayladı.",
            "Android heeft de tekstinvoeropdracht bevestigd."
        ],
        ["p5_type_fail"] = [
            "Android did not confirm text input.",
            "Το Android δεν επιβεβαίωσε την εισαγωγή κειμένου.",
            "Android hat die Texteingabe nicht bestätigt.",
            "Android n’a pas confirmé la saisie de texte.",
            "Android no confirmó la entrada de texto.",
            "Android non ha confermato l’inserimento del testo.",
            "O Android não confirmou a entrada de texto.",
            "Android не подтвердил ввод текста.",
            "Android metin girişini onaylamadı.",
            "Android heeft de tekstinvoer niet bevestigd."
        ],
        ["p5_record_requested"] = [
            "Recording requested to TelosShared/Recordings/{0}...",
            "Ζητήθηκε εγγραφή στο TelosShared/Recordings/{0}...",
            "Aufzeichnung in TelosShared/Recordings/{0} angefordert...",
            "Enregistrement demandé vers TelosShared/Recordings/{0}…",
            "Grabación solicitada en TelosShared/Recordings/{0}...",
            "Registrazione richiesta in TelosShared/Recordings/{0}...",
            "Gravação solicitada em TelosShared/Recordings/{0}...",
            "Запрошена запись в TelosShared/Recordings/{0}...",
            "TelosShared/Recordings/{0} konumuna kayıt istendi...",
            "Opname aangevraagd naar TelosShared/Recordings/{0}..."
        ],
        ["p5_app_requested"] = [
            "Requested {0} in its own windowed desktop display (scrcpy).",
            "Ζητήθηκε το {0} σε δικό του παράθυρο επιφάνειας εργασίας (scrcpy).",
            "{0} in einem eigenen Desktop-Fenster angefordert (scrcpy).",
            "{0} demandé dans sa propre fenêtre de bureau (scrcpy).",
            "Se solicitó {0} en su propia ventana de escritorio (scrcpy).",
            "Richiesto {0} nella propria finestra desktop (scrcpy).",
            "Solicitado {0} em sua própria janela de desktop (scrcpy).",
            "Запрошено открытие {0} в отдельном окне рабочего стола (scrcpy).",
            "{0} için ayrı masaüstü penceresi istendi (scrcpy).",
            "{0} aangevraagd in een eigen desktopvenster (scrcpy)."
        ],
        ["p5_auto_symlink"] = [
            "Automatic share directories cannot traverse symbolic links.",
            "Οι φάκελοι αυτόματης κοινής χρήσης δεν μπορούν να διασχίζουν συμβολικούς συνδέσμους.",
            "Automatische Freigabeverzeichnisse dürfen keine symbolischen Links durchlaufen.",
            "Les dossiers de partage automatique ne peuvent pas traverser de liens symboliques.",
            "Las carpetas de uso compartido automático no pueden atravesar enlaces simbólicos.",
            "Le cartelle di condivisione automatica non possono attraversare collegamenti simbolici.",
            "As pastas de compartilhamento automático não podem atravessar links simbólicos.",
            "Папки автоматического обмена не могут проходить через символические ссылки.",
            "Otomatik paylaşım klasörleri sembolik bağlantılardan geçemez.",
            "Mappen voor automatisch delen mogen geen symbolische koppelingen doorlopen."
        ],
        ["p5_auto_dir_changed"] = [
            "Automatic share directories changed.",
            "Οι φάκελοι αυτόματης κοινής χρήσης άλλαξαν.",
            "Die automatischen Freigabeverzeichnisse wurden geändert.",
            "Les dossiers de partage automatique ont changé.",
            "Las carpetas de uso compartido automático cambiaron.",
            "Le cartelle di condivisione automatica sono cambiate.",
            "As pastas de compartilhamento automático mudaram.",
            "Папки автоматического обмена изменились.",
            "Otomatik paylaşım klasörleri değişti.",
            "De mappen voor automatisch delen zijn gewijzigd."
        ],
        ["p5_skip_host"] = [
            "Skipped an unsafe, oversized or incomplete host share file; source retained.",
            "Παραλείφθηκε μη ασφαλές, υπερβολικά μεγάλο ή ελλιπές αρχείο του υπολογιστή. Το αρχικό αρχείο διατηρήθηκε.",
            "Eine unsichere, zu große oder unvollständige Host-Freigabedatei wurde übersprungen. Die Quelle bleibt erhalten.",
            "Un fichier partagé de l’hôte, dangereux, trop volumineux ou incomplet, a été ignoré. Le fichier source est conservé.",
            "Se omitió un archivo compartido del anfitrión no seguro, demasiado grande o incompleto. Se conserva el original.",
            "Ignorato un file condiviso dell’host non sicuro, troppo grande o incompleto. L’originale è conservato.",
            "Um arquivo compartilhado do anfitrião inseguro, grande demais ou incompleto foi ignorado. O original foi mantido.",
            "Небезопасный, слишком большой или неполный файл хоста пропущен. Исходный файл сохранён.",
            "Güvenli olmayan, fazla büyük veya eksik ana sistem dosyası atlandı. Kaynak korundu.",
            "Een onveilig, te groot of onvolledig gedeeld hostbestand is overgeslagen. Het bronbestand is behouden."
        ],
        ["p5_copied_host"] = [
            "Shared host file copied to Android; no APK was installed.",
            "Το κοινόχρηστο αρχείο του υπολογιστή αντιγράφηκε στο Android. Δεν εγκαταστάθηκε APK.",
            "Die freigegebene Host-Datei wurde nach Android kopiert. Es wurde kein APK installiert.",
            "Le fichier partagé de l’hôte a été copié vers Android. Aucun APK n’a été installé.",
            "El archivo compartido del anfitrión se copió en Android. No se instaló ningún APK.",
            "Il file condiviso dell’host è stato copiato in Android. Nessun APK è stato installato.",
            "O arquivo compartilhado do anfitrião foi copiado para o Android. Nenhum APK foi instalado.",
            "Общий файл хоста скопирован в Android. APK не устанавливался.",
            "Paylaşılan ana sistem dosyası Android'e kopyalandı. APK kurulmadı.",
            "Gedeeld hostbestand naar Android gekopieerd. Er is geen APK geïnstalleerd."
        ],
        ["p5_host_fail"] = [
            "Host share file was not published. Source retained; retry manually.",
            "Το κοινόχρηστο αρχείο του υπολογιστή δεν μεταφέρθηκε. Το αρχικό αρχείο διατηρήθηκε. Δοκιμάστε χειροκίνητα.",
            "Die Host-Freigabedatei wurde nicht bereitgestellt. Die Quelle bleibt erhalten. Versuchen Sie es manuell.",
            "Le fichier partagé de l’hôte n’a pas été transféré. Le fichier source est conservé. Réessayez manuellement.",
            "El archivo compartido del anfitrión no se transfirió. Se conserva el original. Reinténtelo manualmente.",
            "Il file condiviso dell’host non è stato trasferito. L’originale è conservato. Riprova manualmente.",
            "O arquivo compartilhado do anfitrião não foi transferido. O original foi mantido. Tente novamente manualmente.",
            "Общий файл хоста не передан. Исходный файл сохранён. Повторите вручную.",
            "Ana sistem paylaşım dosyası yayımlanmadı. Kaynak korundu. Elle yeniden deneyin.",
            "Gedeeld hostbestand is niet overgezet. Het bronbestand is behouden; probeer handmatig opnieuw."
        ],
        ["p5_received_guest"] = [
            "Received a bounded Android share file without overwriting existing host files.",
            "Λήφθηκε αρχείο του Android εντός των ορίων, χωρίς αντικατάσταση υπαρχόντων αρχείων του υπολογιστή.",
            "Eine Android-Freigabedatei innerhalb der Grenzen wurde empfangen, ohne vorhandene Host-Dateien zu überschreiben.",
            "Un fichier partagé Android dans les limites a été reçu sans écraser les fichiers existants de l’hôte.",
            "Se recibió un archivo compartido de Android dentro de los límites sin sobrescribir archivos existentes del anfitrión.",
            "Ricevuto un file condiviso Android entro i limiti senza sovrascrivere i file esistenti dell’host.",
            "Um arquivo compartilhado do Android dentro dos limites foi recebido sem sobrescrever arquivos existentes do anfitrião.",
            "Получен общий файл Android в пределах ограничений без перезаписи файлов хоста.",
            "Sınırlar dahilinde bir Android paylaşım dosyası alındı; mevcut ana sistem dosyalarının üzerine yazılmadı.",
            "Een gedeeld Android-bestand binnen de limieten is ontvangen zonder bestaande hostbestanden te overschrijven."
        ],
        ["p5_guest_fail"] = [
            "Android share file was not published. Guest file retained; retry manually.",
            "Το κοινόχρηστο αρχείο του Android δεν μεταφέρθηκε. Το αρχείο στη VM διατηρήθηκε. Δοκιμάστε χειροκίνητα.",
            "Die Android-Freigabedatei wurde nicht bereitgestellt. Die Gastdatei bleibt erhalten. Versuchen Sie es manuell.",
            "Le fichier partagé Android n’a pas été transféré. Le fichier invité est conservé. Réessayez manuellement.",
            "El archivo compartido de Android no se transfirió. Se conserva el archivo del invitado. Reinténtelo manualmente.",
            "Il file condiviso Android non è stato trasferito. Il file del guest è conservato. Riprova manualmente.",
            "O arquivo compartilhado do Android não foi transferido. O arquivo do convidado foi mantido. Tente novamente manualmente.",
            "Общий файл Android не передан. Файл в гостевой системе сохранён. Повторите вручную.",
            "Android paylaşım dosyası yayımlanmadı. Misafir dosya korundu. Elle yeniden deneyin.",
            "Gedeeld Android-bestand is niet overgezet. Het gastbestand is behouden; probeer handmatig opnieuw."
        ],
        ["p5_session_limit"] = [
            "Automatic sharing paused for this session (128 files / 512 MiB maximum); use explicit transfer for other files.",
            "Η αυτόματη κοινή χρήση τέθηκε σε παύση για τη συνεδρία (έως 128 αρχεία / 512 MiB). Μεταφέρετε ρητά τα υπόλοιπα αρχεία.",
            "Automatische Freigabe für diese Sitzung pausiert (maximal 128 Dateien / 512 MiB). Übertragen Sie weitere Dateien ausdrücklich.",
            "Partage automatique suspendu pour cette session (128 fichiers / 512 Mio maximum). Transférez explicitement les autres fichiers.",
            "Uso compartido automático en pausa para esta sesión (máximo 128 archivos / 512 MiB). Transfiera explícitamente los demás archivos.",
            "Condivisione automatica sospesa per questa sessione (massimo 128 file / 512 MiB). Trasferisci esplicitamente gli altri file.",
            "Compartilhamento automático pausado nesta sessão (máximo de 128 arquivos / 512 MiB). Transfira explicitamente os demais arquivos.",
            "Автоматический обмен приостановлен на этот сеанс (максимум 128 файлов / 512 МиБ). Остальные файлы передавайте явно.",
            "Otomatik paylaşım bu oturum için duraklatıldı (en fazla 128 dosya / 512 MiB). Diğer dosyaları açıkça aktarın.",
            "Automatisch delen is voor deze sessie gepauzeerd (maximaal 128 bestanden / 512 MiB). Zet overige bestanden uitdrukkelijk over."
        ],
        ["p5_bridge_stopped"] = [
            "Automatic file bridge stopped safely. Source files were not removed.",
            "Η αυτόματη μεταφορά αρχείων σταμάτησε με ασφάλεια. Τα αρχικά αρχεία δεν αφαιρέθηκαν.",
            "Die automatische Dateibrücke wurde sicher angehalten. Die Quelldateien wurden nicht entfernt.",
            "Le transfert automatique de fichiers s’est arrêté de façon sûre. Les fichiers sources n’ont pas été supprimés.",
            "La transferencia automática de archivos se detuvo de forma segura. No se eliminaron los archivos originales.",
            "Il trasferimento automatico dei file si è arrestato in sicurezza. I file originali non sono stati rimossi.",
            "A transferência automática de arquivos foi interrompida com segurança. Os arquivos originais não foram removidos.",
            "Автоматический обмен файлами безопасно остановлен. Исходные файлы не удалены.",
            "Otomatik dosya aktarımı güvenle durduruldu. Kaynak dosyalar kaldırılmadı.",
            "Automatische bestandsoverdracht is veilig gestopt. De bronbestanden zijn niet verwijderd."
        ],
        ["p5_fast_symlink"] = [
            "Fast shared folder cannot traverse a symbolic link.",
            "Ο φάκελος γρήγορης κοινής χρήσης δεν μπορεί να διασχίζει συμβολικό σύνδεσμο.",
            "Der Schnellfreigabeordner darf keinen symbolischen Link durchlaufen.",
            "Le dossier de partage rapide ne peut pas traverser de lien symbolique.",
            "La carpeta de uso compartido rápido no puede atravesar un enlace simbólico.",
            "La cartella di condivisione rapida non può attraversare un collegamento simbolico.",
            "A pasta de compartilhamento rápido não pode atravessar um link simbólico.",
            "Папка быстрого обмена не может проходить через символическую ссылку.",
            "Hızlı paylaşım klasörü sembolik bağlantıdan geçemez.",
            "De map voor snel delen mag geen symbolische koppeling doorlopen."
        ],
        ["p5_scrcpy_start"] = [
            "Unable to start scrcpy.",
            "Δεν ήταν δυνατή η εκκίνηση του scrcpy.",
            "scrcpy konnte nicht gestartet werden.",
            "Impossible de démarrer scrcpy.",
            "No se pudo iniciar scrcpy.",
            "Impossibile avviare scrcpy.",
            "Não foi possível iniciar o scrcpy.",
            "Не удалось запустить scrcpy.",
            "scrcpy başlatılamadı.",
            "scrcpy kon niet worden gestart."
        ],
        ["p5_scrcpy_early"] = [
            "scrcpy exited before startup (exit {0}); use a version supporting --no-clipboard-autosync. Telos did not retry without the privacy option.",
            "Το scrcpy τερματίστηκε πριν την εκκίνηση (κωδικός {0}). Χρησιμοποιήστε έκδοση που υποστηρίζει --no-clipboard-autosync. Το Telos δεν δοκίμασε ξανά χωρίς την επιλογή ιδιωτικότητας.",
            "scrcpy wurde vor dem Start beendet (Exit-Code {0}). Verwenden Sie eine Version mit --no-clipboard-autosync. Telos hat es nicht ohne die Datenschutzoption erneut versucht.",
            "scrcpy s’est arrêté avant le démarrage (code {0}). Utilisez une version prenant en charge --no-clipboard-autosync. Telos n’a pas réessayé sans l’option de confidentialité.",
            "scrcpy se cerró antes de arrancar (código {0}). Use una versión compatible con --no-clipboard-autosync. Telos no reintentó sin la opción de privacidad.",
            "scrcpy si è chiuso prima dell’avvio (codice {0}). Usa una versione che supporti --no-clipboard-autosync. Telos non ha riprovato senza l’opzione di riservatezza.",
            "O scrcpy foi encerrado antes da inicialização (código {0}). Use uma versão compatível com --no-clipboard-autosync. O Telos não tentou novamente sem a opção de privacidade.",
            "scrcpy завершился до запуска (код выхода {0}). Используйте версию с поддержкой --no-clipboard-autosync. Telos не повторял запуск без настройки конфиденциальности.",
            "scrcpy başlatılmadan kapandı (çıkış kodu {0}). --no-clipboard-autosync destekleyen bir sürüm kullanın. Telos gizlilik seçeneği olmadan yeniden denemedi.",
            "scrcpy is gestopt vóór het opstarten (afsluitcode {0}). Gebruik een versie die --no-clipboard-autosync ondersteunt. Telos heeft niet opnieuw geprobeerd zonder de privacyoptie."
        ],
        ["p5_scrcpy_late"] = [
            "scrcpy exited (code {0}); Telos did not retry without the privacy option.",
            "Το scrcpy τερματίστηκε (κωδικός {0}). Το Telos δεν δοκίμασε ξανά χωρίς την επιλογή ιδιωτικότητας.",
            "scrcpy wurde beendet (Code {0}). Telos hat es nicht ohne die Datenschutzoption erneut versucht.",
            "scrcpy s’est arrêté (code {0}). Telos n’a pas réessayé sans l’option de confidentialité.",
            "scrcpy se cerró (código {0}). Telos no reintentó sin la opción de privacidad.",
            "scrcpy si è chiuso (codice {0}). Telos non ha riprovato senza l’opzione di riservatezza.",
            "O scrcpy foi encerrado (código {0}). O Telos não tentou novamente sem a opção de privacidade.",
            "scrcpy завершился (код {0}). Telos не повторял запуск без настройки конфиденциальности.",
            "scrcpy kapandı (kod {0}). Telos gizlilik seçeneği olmadan yeniden denemedi.",
            "scrcpy is gestopt (code {0}). Telos heeft niet opnieuw geprobeerd zonder de privacyoptie."
        ],
    };

    internal static IReadOnlyCollection<string> Keys => Entries.Keys;
    internal static bool TryGet(string code, string key, out string value)
    {
        int index = Array.IndexOf(Languages, code);
        if (index >= 0 && Entries.TryGetValue(key, out var variants) && variants.Length == Languages.Length)
        {
            value = variants[index];
            return true;
        }
        value = string.Empty;
        return false;
    }
}
