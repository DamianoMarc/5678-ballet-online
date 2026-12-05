# Controlli di sicurezza prima della produzione

## 1. Test del backend
    mvn test
Devono passare tutti. Usano un database in memoria.

## 2. Librerie con vulnerabilita' note
Richiedi una chiave gratuita NVD (nvd.nist.gov/developers/request-an-api-key), poi in PowerShell:

    $env:NVD_API_KEY = "la-tua-chiave"
    mvn verify -DskipTests -Psicurezza "-DnvdApiKey=$env:NVD_API_KEY"

La prima volta il download e' lungo. La build fallisce con vulnerabilita' di gravita' 7 o superiore.
Report: target/dependency-check-report.html

## 3. Scansione dell'app avviata (OWASP ZAP, serve Docker Desktop)
Con l'app avviata in locale:

    docker run --rm -v "${PWD}:/zap/wrk" -t ghcr.io/zaproxy/zaproxy:stable zap-baseline.py -t http://host.docker.internal:8080 -r zap-report.html

E' una scansione passiva e non raggiunge le API protette. Scansiona solo sistemi tuoi.

## 4. GitHub
.github/workflows/sicurezza.yml esegue i punti 1 e 2 a ogni push e ogni lunedi'.
Aggiungi il secret NVD_API_KEY nelle impostazioni del repository.

## Limiti
Questi controlli non sostituiscono un penetration test. I test girano su H2: online il database e' PostgreSQL,
quindi dopo il deploy prova a mano prenotazione, annullamento e limite dei posti.
