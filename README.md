# Salvadaclaudio — Edizione Zero-Data (GitHub & Android)

Versione pulita del codice sorgente **priva di qualsiasi dato personale** (nessuna transazione, nessun IBAN, nessun cedolino, nessuna carta, nessun saldo nel codice). Pensata per essere ospitata su un repository GitHub (privato o pubblico) e compilata automaticamente in APK tramite GitHub Actions.

## Come funziona (Privacy-First)

1. **Carica questo progetto su GitHub** (consigliato: repository **Privato**).
2. **Compila l'APK automaticamente:** vai su **Actions** → avvia/attendi il workflow **`Build Android APK`** → scarica l'artefatto **`Salvadaclaudio-v1.8.1-zerodata.apk`**.
3. **Installa sul dispositivo** (Smartphone e/o Tablet Android).
4. **Importa i tuoi dati in locale:** al primo avvio vedrai il banner **Modalità Zero-Data attiva** → tocca **📂 Importa Backup JSON** e seleziona il tuo file `salvadaclaudio-backup-dati-*.json` salvato localmente.
5. **Sincronizzazione multi-dispositivo (opzionale):** in **⚙️ Impostazioni → ☁️ Sync** inserisci il tuo token GitHub + una **chiave di cifratura** direttamente nell'app (mai nel codice) per sincronizzare Smartphone e Tablet in modo cifrato.

## Sicurezza & `.gitignore`
Il file `.gitignore` blocca automaticamente `*backup*.json`, `*.pdf`, `*.xls`, `*.xlsx`, `*.csv`, `.env` e file HTML standalone per impedire caricamenti accidentali di dati finanziari sul repository.
