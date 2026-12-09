# Deploy di 5.6.7.8 Ballet su Render + Neon

## Struttura del repository (radice)

```
Dockerfile
.dockerignore
render.yaml
pom.xml
src/main/java/it/ballet5678/booking/...        (BalletApplication.java con @EnableScheduling)
src/main/resources/application.properties
src/main/resources/application-online.properties   <- sostituisci con quello del kit
src/main/resources/static/                      (html, js, css, manifest, logo.png, icon-*.png, apple-touch-icon.png, fonts/)
```

Dentro `static/` devono esserci anche `logo.png`, `icon-192.png`, `icon-512.png` e `apple-touch-icon.png`: la pagina e i manifest li richiamano.

## 1. Database su Neon (PostgreSQL)

1. Crea un progetto su neon.tech, regione **AWS Europe (Frankfurt)**.
2. Dalla schermata Connect scegli la connessione **diretta** (senza `-pooler` nell'host): il pool dell'app e' gia' piccolo.
3. Annota host, database, utente e password. Costruisci:
   - `DB_URL` = `jdbc:postgresql://HOST/NOMEDB?sslmode=require`
   - `DB_USER`, `DB_PASSWORD` separati.

Non usare il Postgres gratuito di Render: scade dopo 30 giorni e non ha backup.

## 2. Servizio su Render

1. Carica il repository su GitHub (privato va bene).
2. Render > New > Blueprint > scegli il repository. Legge `render.yaml`.
3. Compila le variabili richieste:
   - `ADMIN_EMAIL`: email dell'admin
   - `ADMIN_PASSWORD`: almeno 12 caratteri (provvisoria, la cambi al primo accesso)
   - `DB_URL`, `DB_USER`, `DB_PASSWORD`: da Neon
   - `JWT_SECRET` e' generato da Render: non cambiarlo piu', altrimenti tutti vengono disconnessi.
4. Primo deploy: 4-6 minuti (compilazione Maven). Poi apri `https://NOME.onrender.com`.
5. Accedi su `/admin.html` con `ADMIN_EMAIL` e `ADMIN_PASSWORD`, scegli la nuova password.
6. Dopo il primo accesso puoi cancellare `ADMIN_PASSWORD` dalle variabili. Non impostare mai `ADMIN_RESET=true` e lasciarlo: reimposta l'admin a ogni avvio.

## 3. Controlli dopo il primo deploy

- `https://NOME.onrender.com/api/health` risponde `{"status":"ok"}`.
- Nei Logs di Render non ci sono errori Hibernate (le tabelle le crea `ddl-auto=update`).
- Registra un utente di prova, abilitalo, iscrivilo a un corso, crea una lezione e prenota da telefono.
- Pannello admin "In diretta": il pallino verde indica che il tempo reale e' collegato.
- **Rate limit:** fai 6 login sbagliati con la stessa email da un dispositivo, poi prova a entrare da un altro dispositivo con un'altra rete: il secondo non deve essere bloccato. Se lo e', l'app vede un solo IP (quello del proxy): scrivimelo e lo sistemo.

## 4. Piano gratuito: cosa aspettarsi

- Dopo 15 minuti senza traffico il servizio si spegne; la prima richiesta attende circa 1 minuto.
- Un monitor gratuito (UptimeRobot) che chiama `/api/health` ogni 5 minuti lo tiene sveglio (rientra nelle 750 ore mensili con un solo servizio).
- Il disco e' temporaneo: per questo dati e chiave JWT non stanno sul filesystem.
- Neon va in pausa dopo qualche minuto senza query e si risveglia in circa un secondo.
- Per un uso reale con allieve che prenotano alle 18:00 conviene un piano a pagamento di Render (niente sleep, piu' CPU): il login con BCrypt costo 12 sulla CPU del piano gratuito e' lento.

## 5. Dominio proprio

Render > Settings > Custom Domains: aggiungi il dominio, crea il record CNAME indicato; il certificato HTTPS e' automatico.

## 6. Prima di renderlo pubblico

- Completa `privacy.html`: titolare, base giuridica, durata di conservazione, regione dei server (Render Frankfurt, Neon Frankfurt) e accordi sul trattamento dei dati. Ora e' una bozza con segnaposto.
- Controlla i backup: `BackupService` e' spento online; si usa il ripristino a un punto nel tempo di Neon (la durata dipende dal piano).
- Per modifiche future allo schema considera Flyway al posto di `ddl-auto=update`.
