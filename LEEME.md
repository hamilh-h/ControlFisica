# Control Física — control de PowerPoint desde el celu (Bluetooth LE)

## Usarlo
1. Prendé el Bluetooth en la PC y en el celu (no hace falta vincularlos).
2. Abrí la presentación en PowerPoint.
3. Doble clic en `pc/iniciar.bat` (instala `pywin32` y `bleak` la primera vez).
4. En el celu abrí **Control Física** y tocá **Conectar**. La PC lo encuentra sola.

## Controles
- Tocar la zona grande o Volumen +: siguiente
- Anterior o Volumen −: diapositiva anterior
- Ejercicios: lista con el título de cada diapositiva
- Iniciar / Terminar, Pantalla negra
- Cronómetro: arranca solo al iniciar; tocalo para reiniciarlo

## APK
Se compila solo en GitHub Actions con cada push (artifact `ControlFisica-apk`).
