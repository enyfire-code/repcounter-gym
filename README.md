# RepCounter Gym 1.2

Progetto Android Studio in Kotlin + Jetpack Compose per Samsung Galaxy S25.

## Funzioni incluse
- UI nera durante l'allenamento
- Schermo mantenuto acceso
- Lettura del sensore TYPE_LINEAR_ACCELERATION
- Conteggio sperimentale basato su attraversamenti di soglia sull'asse dominante
- Profili iniziali di tempo concentrico/eccentrico per sei esercizi
- Feedback di ritmo e vibrazione a ripetizione riconosciuta
- Sensibilità regolabile

## Aprire e compilare
1. Installa Android Studio (versione recente) e Android SDK 35.
2. Estrai la cartella e apri `RepCounterGym` in Android Studio.
3. Attendi la sincronizzazione Gradle.
4. Collega il Galaxy S25 con Debug USB attivo.
5. Premi Run. Per creare un APK: Build > Build Bundle(s) / APK(s) > Build APK(s).

## Compilazione automatica (GitHub)
A ogni push su `main`, GitHub Actions (`.github/workflows/build.yml`) compila l'APK e lo pubblica
sul ramo `apk` come `RepCounterGym.apk` (in caso di errore il log va sul ramo `apk-log`).
Il `versionCode` è il numero di build di GitHub, quindi ogni APK si installa sopra il precedente.

### Firma
Per aggiornare l'app senza disinstallarla serve sempre la stessa chiave. La chiave **non è nel repo**:
va inserita in *Settings → Secrets and variables → Actions* con questi secret:
`KEYSTORE_B64` (file .jks in base64), `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`.
Senza secret l'APK viene firmato con una chiave debug casuale: funziona, ma ogni nuova build
richiede di disinstallare la precedente (perdendo i dati).

### Installare sul telefono
Scarica `RepCounterGym.apk` dal ramo `apk` e aprilo; la prima volta Android chiede di
consentire l'installazione da "origini sconosciute" per il browser/gestore file.

## Novità 1.2
- Rispetta le barre di sistema (Android 15 edge-to-edge) e la schermata scorre.
- Barra "TU": posizione stimata del carico (doppia integrazione dell'accelerazione con scala automatica: indicativa, non in cm). Verde se segue la guida, gialla se si discosta. Pulsante per invertire il verso.
- Barra "GUIDA": movimento ideale da seguire secondo i tempi dell'esercizio (spinta, pausa 0,5 s, ritorno, pausa 0,5 s), parte da AVVIA.

## Novità 1.1
- Corretto: la prima ripetizione della serie non veniva conteggiata.
- Fallback reale su accelerometro (con filtro gravità) se manca il sensore lineare.
- Gradle wrapper e compilazione automatica su GitHub.

## Limiti importanti della versione 1.x
Questo è un prototipo iniziale, non ancora un contatore validato. Il riconoscimento usa il segnale di accelerazione lineare lungo l'asse dominante selezionato nei primi campioni. L'orientamento, il fissaggio, il tipo di macchina e le vibrazioni possono causare falsi conteggi o ripetizioni perse. Va provato prima senza carichi pericolosi e confrontato manualmente con il conteggio reale.

I tempi (ad esempio 1,5 s in spinta e 2,5 s in ritorno) sono riferimenti iniziali configurabili nel codice, non prescrizioni universali. La velocità lineare in m/s non viene stimata: il telefono non conosce la corsa effettiva della macchina.

## Prossimi miglioramenti consigliati
- Procedura guidata di calibrazione per ogni macchina
- Selezione del verso concentrico/eccentrico per ogni esercizio
- Algoritmo basato su finestre, picchi e isteresi per ridurre doppi conteggi
- Storico locale delle serie
- Timer recupero e regolazione dei tempi da interfaccia
