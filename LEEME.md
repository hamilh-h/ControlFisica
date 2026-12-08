# Control Física — control de PowerPoint desde el celu por Bluetooth

- `pc/` → programa en Python que controla PowerPoint (Windows).
- `android/` → app del celu (Kotlin).

## 1. Vincular el celu con la PC (una sola vez)
Configuración de Windows → Bluetooth y dispositivos → Agregar dispositivo → elegí el celu y aceptá el código en los dos.

## 2. Crear el puerto COM entrante en la PC (una sola vez)
1. Configuración → Bluetooth y dispositivos → Dispositivos → **Más opciones de Bluetooth**.
2. Pestaña **Puertos COM** → **Agregar…** → **Entrante** → Aceptar.
3. Anotá el número (ej. COM5). Ese es el que elegís al abrir el programa.

## 3. Programa de la PC
1. Abrí la presentación en PowerPoint.
2. Doble clic en `pc/iniciar.bat` (instala `pyserial` y `pywin32` la primera vez).
3. Elegí el número del puerto **entrante** del paso 2.

## 4. App del celu
Opción A — GitHub: subí la carpeta `ControlFisica` a un repo. En la pestaña **Actions** se compila sola; descargás `ControlFisica-apk` y lo instalás.

Opción B — Android Studio: File → Open → carpeta `android` → Build → Build APK(s).

## 5. Usarla
Conectar → elegís la PC → listo.

- Tocar la zona grande: siguiente
- Anterior: diapositiva anterior
- Ejercicios: lista con el título de cada diapositiva, tocás una y salta
- Iniciar / Terminar: arranca o cierra la presentación
- Pantalla negra: oscurece la proyección (tocar de nuevo para volver)
- Volumen +: siguiente · Volumen −: anterior
- Cronómetro: arranca solo al iniciar; tocalo para ponerlo en 00:00

Tip: para que la lista se lea bien, poné el título de cada diapositiva en el cuadro de **título** (ej. "Ejercicio 3 – Choque elástico").
