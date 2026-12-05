# Mettere l'app online (Render + Neon)

Chiunque abbia l'indirizzo puo' chiedere un account, ma prenota solo chi viene **abilitato** dall'admin.

## 1. Database (Neon)
1. Crea un progetto su neon.com, regione europea (Francoforte).
2. Dai dati di connessione ricava:
   - `DB_URL` = `jdbc:postgresql://HOST/NOMEDB?sslmode=require` (senza utente e password)
   - `DB_USER`, `DB_PASSWORD`

## 2. Codice (GitHub)
Carica questa cartella in un repository **privato**. La cartella `dati` non va caricata (e' gia' in .gitignore).

## 3. Programma (Render)
1. New > Web Service > il repository. Runtime: **Docker**. Regione: Frankfurt.
2. Istanza: **Starter** (a pagamento) consigliata. Quella gratuita si spegne dopo 15 minuti senza visite
   e impiega circa un minuto a ripartire.
3. Variabili d'ambiente:

| Nome | Valore |
|---|---|
| DB_URL, DB_USER, DB_PASSWORD | dal punto 1 |
| JWT_SECRET | almeno 32 caratteri casuali (`openssl rand -base64 48`) |
| ADMIN_EMAIL | la tua email |
| ADMIN_PASSWORD | provvisoria, almeno 12 caratteri |

4. Health check path: `/api/health`. Una sola istanza (limiti e aggiornamenti in diretta stanno in memoria).
5. Deploy, poi apri `/admin.html`, accedi, cambia la password e **cancella la variabile ADMIN_PASSWORD**:
   serve solo alla creazione dell'admin.

Password admin dimenticata: imposta ADMIN_PASSWORD nuova e ADMIN_RESET=true, riavvia, poi togli entrambe.

## 4. Indirizzo (facoltativo)
Per `prenota.5678ballet.it`: aggiungi il dominio in Render (Custom Domains) e crea su OVH il record CNAME indicato.
Il record del sito principale non va toccato.

## 5. Abilitare gli allievi
Gestione > Utenti: **Abilita**, poi **Corsi**. Le richieste di sconosciuti si possono **Eliminare**.

## Copie di sicurezza
Online la copia automatica locale e' disattivata. Esporta periodicamente il database con `pg_dump`.
