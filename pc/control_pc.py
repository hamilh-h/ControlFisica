import asyncio
import time
import pythoncom
import win32com.client
from bleak import BleakScanner, BleakClient

SERVICIO = "6e400001-b5a3-f393-e0a9-e50e24dcca9e"
RX = "6e400002-b5a3-f393-e0a9-e50e24dcca9e"
TX = "6e400003-b5a3-f393-e0a9-e50e24dcca9e"

PP_RUNNING = 1
PP_BLACK = 3


def presentacion(app):
    if app.Presentations.Count == 0:
        return None
    return app.ActivePresentation


def vista(pres):
    if pres is None:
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


def lista(pres):
    if pres is None:
        return ["ERROR|No hay ninguna presentacion abierta en PowerPoint"]
    lineas = ["LISTA"]
    for slide in pres.Slides:
        t = titulo(slide).replace("|", "/").replace("\n", " ").replace("\r", " ")
        lineas.append(f"S|{slide.SlideIndex}|{t}")
    lineas.append("FIN_LISTA")
    return lineas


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
    if vista(pres) is None:
        pres.SlideShowSettings.Run()
        time.sleep(0.5)


def comando(linea, app):
    pres = presentacion(app)
    partes = linea.split("|")
    cmd = partes[0]

    if cmd == "LISTA":
        return lista(pres)
    if pres is None:
        return ["ERROR|No hay ninguna presentacion abierta en PowerPoint"]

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
            v.State = PP_RUNNING if v.State == PP_BLACK else PP_BLACK
    return []


def es_el_celu(dispositivo, datos):
    return SERVICIO in [u.lower() for u in datos.service_uuids]


async def atender(cliente, app):
    cola = asyncio.Queue()
    buffer = {"txt": ""}

    def al_recibir(_, datos):
        buffer["txt"] += datos.decode("utf-8", errors="ignore")
        while "\n" in buffer["txt"]:
            linea, buffer["txt"] = buffer["txt"].split("\n", 1)
            if linea.strip():
                cola.put_nowait(linea.strip())

    tam = max(20, cliente.mtu_size - 3)

    async def enviar(texto):
        datos = (texto + "\n").encode("utf-8")
        for i in range(0, len(datos), tam):
            await cliente.write_gatt_char(RX, datos[i:i + tam], response=True)

    await cliente.start_notify(TX, al_recibir)
    print("Celu conectado")

    for l in lista(presentacion(app)):
        await enviar(l)

    ultimo_estado = ""
    ultimo_envio = 0
    while cliente.is_connected:
        try:
            linea = await asyncio.wait_for(cola.get(), 0.2)
            print("<-", linea)
            try:
                respuesta = comando(linea, app)
            except Exception as e:
                respuesta = [f"ERROR|{e}"]
            for r in respuesta:
                await enviar(r)
            ultimo_estado = ""
        except asyncio.TimeoutError:
            pass

        try:
            est = estado(presentacion(app))
        except Exception:
            est = "ESTADO|0|0|0|0"
        ahora = time.time()
        if est != ultimo_estado or ahora - ultimo_envio > 2:
            await enviar(est)
            ultimo_estado = est
            ultimo_envio = ahora


async def main():
    pythoncom.CoInitializeEx(pythoncom.COINIT_MULTITHREADED)
    app = win32com.client.Dispatch("PowerPoint.Application")
    print("Abri la app en el celu y toca Conectar.")
    print("Ctrl + C para cerrar.")
    while True:
        print("Buscando el celu...")
        dispositivo = await BleakScanner.find_device_by_filter(es_el_celu, timeout=10)
        if dispositivo is None:
            continue
        try:
            async with BleakClient(dispositivo) as cliente:
                await atender(cliente, app)
        except Exception as e:
            print("Se corto:", e)
        print("Celu desconectado")
        await asyncio.sleep(1)


if __name__ == "__main__":
    try:
        asyncio.run(main())
    except KeyboardInterrupt:
        pass
