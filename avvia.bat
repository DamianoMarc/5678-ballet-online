@echo off
cd /d "%~dp0"
if not exist target\ballet-booking.jar (
  echo Prima installazione: preparo il programma, serve internet solo questa volta...
  call mvn -q -DskipTests package
  if errorlevel 1 goto errore
)
java -jar target\ballet-booking.jar
pause
exit /b
:errore
echo Preparazione non riuscita. Controlla che Java 17+ e Maven siano installati.
pause
