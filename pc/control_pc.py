import time
import serial
import serial.tools.list_ports
import pythoncom
import win32com.client

PP_RUNNING = 1
PP_BLACK = 3


def elegir_puerto():
    puertos = list(serial.tools.list_ports.comports())
    if not puertos:
        print("No hay puertos COM. Crea el puerto entrante en la configuracion de Bluetooth (ver LEEME).")
        input("Enter para salir")
        raise SystemExit
    print("Puertos disponibles:")
    for i, p in enumerate(puertos):
        print(f"  {i + 1}) {p.device} - {p.description}")
    op = input("Numero del puerto ENTRANTE de Bluetooth: ")
    return puertos[int(op) - 1].device


def presentacion(app):
    if app.Presentations.Count == 0:
        return None
    return app.ActivePresentation


def vista(pres):
    if pres is None or pres.SlideShowWindow is None:
        return None
    try:
        return pres.SlideShowWindow.View
    except Exception:
        return None


def titulo(slide):
    try:
        if slide.Shapes.HasTitle:
            t = slide.Shapes.Title.TextFrame.TextRange.Text.strip()
            if t:
                return t
    except Exception:
        pass
    for sh in slide.Shapes:
        try:
            if sh.HasTextFrame and sh.TextFrame.HasText:
                t = sh.TextFrame.TextRange.Text.strip()
                if t:
                    return t.split("\r")[0][:60]
        except Exception:
            pass
    return "(sin titulo)"


def enviar(puerto, texto):
    texto = texto.replace("\n", " ").replace("\r", " ")
    try:
        puerto.write((texto + "\n").encode("utf-8"))
    except serial.SerialTimeoutException:
        pass


def mandar_lista(puerto, pres):
    if pres is None:
        enviar(puerto, "ERROR|No hay ninguna presentacion abierta en PowerPoint")
        return
    enviar(puerto, "LISTA")
    for slide in pres.Slides:
        enviar(puerto, f"S|{slide.SlideIndex}|{titulo(slide).replace('|', '/')}")
    enviar(puerto, "FIN_LISTA")


def estado(pres):
    if pres is None:
        return "ESTADO|0|0|0|0"
    total = pres.Slides.Count
    v = vista(pres)
    if v is None:
        return f"ESTADO|0|{total}|0|0"
    try:
        actual = v.Slide.SlideIndex
    except Exception:
        actual = v.CurrentShowPosition
    negro = 1 if v.State == PP_BLACK else 0
    return f"ESTADO|{actual}|{total}|1|{negro}"


def iniciar(pres):
    if pres is not None and vista(pres) is None:
        pres.SlideShowSettings.Run()
        time.sleep(0.5)


def comando(linea, puerto, app):
    pres = presentacion(app)
    partes = linea.split("|")
    cmd = partes[0]

    if cmd == "LISTA":
        mandar_lista(puerto, pres)
        return
    if pres is None:
        enviar(puerto, "ERROR|No hay ninguna presentacion abierta en PowerPoint")
        return

    if cmd == "INICIAR":
        iniciar(pres)
    elif cmd == "TERMINAR":
        v = vista(pres)
        if v is not None:
            v.Exit()
    elif cmd == "SIG":
        iniciar(pres)
        v = vista(pres)
        if v.State == PP_BLACK:
            v.State = PP_RUNNING
        v.Next()
    elif cmd == "ANT":
        iniciar(pres)
        v = vista(pres)
        if v.State == PP_BLACK:
            v.State = PP_RUNNING
        v.Previous()
    elif cmd == "IR":
        iniciar(pres)
        vista(pres).GotoSlide(int(partes[1]))
    elif cmd == "NEGRO":
        v = vista(pres)
        if v is not None:
            if v.State == PP_BLACK:
                v.State = PP_RUNNING
            else:
                v.State = PP_BLACK


def main():
    pythoncom.CoInitialize()
    app = win32com.client.Dispatch("PowerPoint.Application")
    nombre = elegir_puerto()
    puerto = serial.Serial(nombre, 9600, timeout=0.2, write_timeout=0.5)
    print(f"Escuchando en {nombre}. Conecta el celu desde la app.")
    print("Ctrl + C para cerrar.")

    buffer = ""
    ultimo_estado = ""
    ultimo_envio = 0

    while True:
        try:
            datos = puerto.read(256)
            if datos:
                buffer += datos.decode("utf-8", errors="ignore")
                while "\n" in buffer:
                    linea, buffer = buffer.split("\n", 1)
                    linea = linea.strip()
                    if linea:
                        print("<-", linea)
                        try:
                            comando(linea, puerto, app)
                        except Exception as e:
                            enviar(puerto, f"ERROR|{e}")
                        ultimo_estado = ""

            ahora = time.time()
            try:
                est = estado(presentacion(app))
            except Exception:
                est = "ESTADO|0|0|0|0"
            if est != ultimo_estado or ahora - ultimo_envio > 2:
                enviar(puerto, est)
                ultimo_estado = est
                ultimo_envio = ahora
        except serial.SerialException:
            print("Se corto la conexion. Reintentando...")
            puerto.close()
            time.sleep(2)
            puerto = serial.Serial(nombre, 9600, timeout=0.2, write_timeout=0.5)
        except KeyboardInterrupt:
            break

    puerto.close()


if __name__ == "__main__":
    main()
