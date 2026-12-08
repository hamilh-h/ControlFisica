import time
import socket
import ctypes
from ctypes import wintypes
import pythoncom
import win32com.client

PP_RUNNING = 1
PP_BLACK = 3


class GUID(ctypes.Structure):
    _fields_ = [("Data1", ctypes.c_ulong), ("Data2", ctypes.c_ushort),
                ("Data3", ctypes.c_ushort), ("Data4", ctypes.c_ubyte * 8)]


class SOCKADDR_BTH(ctypes.Structure):
    _pack_ = 1
    _fields_ = [("addressFamily", ctypes.c_ushort), ("btAddr", ctypes.c_ulonglong),
                ("serviceClassId", GUID), ("port", ctypes.c_ulong)]


class SOCKET_ADDRESS(ctypes.Structure):
    _fields_ = [("lpSockaddr", ctypes.c_void_p), ("iSockaddrLength", ctypes.c_int)]


class CSADDR_INFO(ctypes.Structure):
    _fields_ = [("LocalAddr", SOCKET_ADDRESS), ("RemoteAddr", SOCKET_ADDRESS),
                ("iSocketType", ctypes.c_int), ("iProtocol", ctypes.c_int)]


class WSAQUERYSETW(ctypes.Structure):
    _fields_ = [("dwSize", wintypes.DWORD), ("lpszServiceInstanceName", wintypes.LPWSTR),
                ("lpServiceClassId", ctypes.POINTER(GUID)), ("lpVersion", ctypes.c_void_p),
                ("lpszComment", wintypes.LPWSTR), ("dwNameSpace", wintypes.DWORD),
                ("lpNSProviderId", ctypes.c_void_p), ("lpszContext", wintypes.LPWSTR),
                ("dwNumberOfProtocols", wintypes.DWORD), ("lpafpProtocols", ctypes.c_void_p),
                ("lpszQueryString", wintypes.LPWSTR), ("dwNumberOfCsAddrs", wintypes.DWORD),
                ("lpcsaBuffer", ctypes.POINTER(CSADDR_INFO)), ("dwOutputFlags", wintypes.DWORD),
                ("lpBlob", ctypes.c_void_p)]


registro = []


def publicar_servicio(canal, mac):
    uuid = GUID(0x00001101, 0x0000, 0x1000, (ctypes.c_ubyte * 8)(0x80, 0x00, 0x00, 0x80, 0x5F, 0x9B, 0x34, 0xFB))
    direccion = SOCKADDR_BTH(32, mac, uuid, canal)
    info = CSADDR_INFO()
    info.LocalAddr.lpSockaddr = ctypes.cast(ctypes.pointer(direccion), ctypes.c_void_p)
    info.LocalAddr.iSockaddrLength = ctypes.sizeof(direccion)
    info.RemoteAddr.lpSockaddr = ctypes.cast(ctypes.pointer(direccion), ctypes.c_void_p)
    info.RemoteAddr.iSockaddrLength = ctypes.sizeof(direccion)
    info.iSocketType = 1
    info.iProtocol = 3
    q = WSAQUERYSETW()
    q.dwSize = ctypes.sizeof(q)
    q.lpszServiceInstanceName = "Control Fisica"
    q.lpszComment = "Control de PowerPoint"
    q.lpServiceClassId = ctypes.pointer(uuid)
    q.dwNameSpace = 16
    q.dwNumberOfCsAddrs = 1
    q.lpcsaBuffer = ctypes.pointer(info)
    registro.extend([uuid, direccion, info, q])
    r = ctypes.windll.ws2_32.WSASetServiceW(ctypes.byref(q), 0, 0)
    if r != 0:
        print("No se pudo publicar el servicio Bluetooth. Error:", ctypes.windll.ws2_32.WSAGetLastError())


def crear_servidor():
    srv = socket.socket(socket.AF_BLUETOOTH, socket.SOCK_STREAM, socket.BTPROTO_RFCOMM)
    canal = None
    for c in range(1, 31):
        try:
            srv.bind(("00:00:00:00:00:00", c))
            canal = c
            break
        except OSError:
            pass
    if canal is None:
        print("No hay canal Bluetooth libre.")
        input("Enter para salir")
        raise SystemExit
    srv.listen(1)
    print("Escuchando en el canal Bluetooth", canal)
    srv.settimeout(1)
    mac = 0
    try:
        mac = int(srv.getsockname()[0].replace(":", ""), 16)
    except Exception:
        pass
    publicar_servicio(canal, mac)
    return srv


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
    puerto.sendall((texto + "\n").encode("utf-8"))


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
    srv = crear_servidor()
    print("Listo. Toca Conectar en el celu y elegi esta PC.")
    print("Ctrl + C para cerrar.")

    while True:
        try:
            puerto, _ = srv.accept()
        except socket.timeout:
            continue
        except KeyboardInterrupt:
            break
        print("Celu conectado")
        puerto.settimeout(0.2)
        buffer = ""
        ultimo_estado = ""
        ultimo_envio = 0
        try:
            while True:
                try:
                    datos = puerto.recv(256)
                    if not datos:
                        break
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
                except socket.timeout:
                    pass

                ahora = time.time()
                try:
                    est = estado(presentacion(app))
                except Exception:
                    est = "ESTADO|0|0|0|0"
                if est != ultimo_estado or ahora - ultimo_envio > 2:
                    enviar(puerto, est)
                    ultimo_estado = est
                    ultimo_envio = ahora
        except KeyboardInterrupt:
            puerto.close()
            break
        except OSError:
            pass
        puerto.close()
        print("Celu desconectado. Esperando de nuevo...")

    srv.close()


if __name__ == "__main__":
    main()
