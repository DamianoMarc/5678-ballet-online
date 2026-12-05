# 5.6.7.8 Ballet - Prenotazioni (uso interno)

> Per la versione su internet (prenotazioni da casa) segui **ONLINE.md**. Quanto sotto riguarda l'uso solo in palestra.

Il programma gira su un PC della scuola. Allievi e staff lo aprono dal browser del telefono, sullo stesso Wi-Fi.
**Fuori da quel Wi-Fi l'app non si raggiunge**, quindi anche le prenotazioni delle 18:00 si fanno solo se collegati.

## Installazione (una volta)
1. Installa Java 17 o superiore e Maven.
2. Avvia `avvia.bat` (Windows) o `./avvia.sh` (Mac/Linux). La prima volta scarica le librerie (serve internet).
3. Se Windows chiede il permesso del firewall, consenti sulle **reti private** (la rete della scuola deve essere impostata come privata).
4. Apri `dati/primo-accesso.txt`, vai su http://localhost:8080/admin.html, accedi e cambia la password.

Dopo aver modificato il codice, cancella la cartella `target` per ricompilare.

## Telefoni
- L'indirizzo (es. http://192.168.1.50:8080) compare nella finestra del programma e in Gestione > Utenti.
- Nel router assegna al PC un indirizzo IP fisso, altrimenti l'indirizzo può cambiare.
- Icona in home: iPhone Safari > Condividi > Aggiungi a Home; Android Chrome > menu > Aggiungi a schermata Home.
- Staff: stessa cosa aprendo `/admin.html`.

## Uso quotidiano
- Il PC deve restare acceso, senza sospensione, quando si deve prenotare.
- Nuovi allievi: si registrano, poi in Utenti premi **Approva** e assegna i **Corsi**.
- Password dimenticata: Utenti > **Nuova password**.
- Password admin dimenticata: crea il file vuoto `dati/reimposta-admin` e riavvia.
- Lezione annullata: l'app mostra chi avvisare (non ci sono email).

## Dati e sicurezza
- Tutto è nella cartella `dati`. Copie automatiche in `dati/backup` (ultime 14 giornate). Copiale ogni tanto su una chiavetta.
- Ripristino: ferma il programma ed estrai lo zip del backup dentro `dati`.
- La connessione è HTTP: usa un Wi-Fi con password, non una rete aperta. Non aprire porte sul router.
- Completa `privacy.html` (in `src/main/resources/static`) prima di far registrare le persone.

## Impostazioni
In `src/main/resources/application.properties`: posti (18), apertura (18), annullamento (120 minuti),
assenze prima del blocco (3 in 30 giorni, blocco di 7 giorni).
