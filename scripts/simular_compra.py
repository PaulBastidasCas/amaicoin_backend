#!/usr/bin/env python3
"""Simula una compra en AmaiCoin desde el navegador, con tu backend y Google de verdad.

Se ejecuta en la carpeta del backend, donde está el .env, con Docker encendido:
    python3 scripts/simular_compra.py

Abre http://localhost:5173. Ahí preparas la tienda como administrador, te registras como estudiante con otra cuenta de
Google, pides, pagas en efectivo o con DeUna, y entregas el pedido.

Usa una base aparte, amaicoin_simulacion, y no envía correos. Al terminar borra esa base y las capturas que subió a
Cloudinary. Solo usa la biblioteca estándar de Python. No muestra tus claves.
"""
import hashlib
import http.client
import json
import os
import re
import shutil
import signal
import socket
import subprocess
import sys
import threading
import time
import urllib.parse
import urllib.request
import webbrowser
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path

CONTENEDOR = os.environ.get("AMAICOIN_DB", "amaicoin-db")
BASE = "amaicoin_simulacion"
PUERTO_API = 8090
PUERTO_PAGINA = 5173
REGISTRO = Path("target/simulacion-backend.log")

PAGINA = r"""<!doctype html>
<html lang="es">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>AmaiCoin · Simula una compra</title>
<style>
  :root { color-scheme: light dark; --fondo: light-dark(#f4f6f3, #141815); --hoja: light-dark(#fff, #1d231f);
    --texto: light-dark(#1b241e, #e8eee9); --suave: light-dark(#59665d, #a3b0a7); --linea: light-dark(#d8dfd9, #37413a);
    --acento: light-dark(#17693f, #6fce9b); --sobre: light-dark(#fff, #0d1a12); --mal: light-dark(#a3231b, #ff9d93);
    --aviso: light-dark(#fdf0d2, #3b2f12); }
  * { box-sizing: border-box; }
  body { margin: 0; background: var(--fondo); color: var(--texto); font: 16px/1.5 system-ui, sans-serif; }
  main { max-width: 68rem; margin: 0 auto; padding: 1.5rem 1rem 4rem; }
  header { display: flex; flex-wrap: wrap; gap: .5rem 1rem; align-items: center; justify-content: space-between; margin-bottom: 1rem; }
  h1 { font-size: 1.5rem; margin: 0; } h2 { font-size: 1.1rem; margin: 0 0 .5rem; } h3 { font-size: 1rem; margin: 1.25rem 0 .5rem; }
  p { margin: 0 0 .75rem; } .suave { color: var(--suave); font-size: .92rem; }
  .hoja { background: var(--hoja); border: 1px solid var(--linea); border-radius: 10px; padding: 1.1rem; margin-bottom: 1rem; }
  .dos { display: grid; grid-template-columns: repeat(auto-fit, minmax(min(100%, 22rem), 1fr)); gap: 1rem; align-items: start; }
  button { font: inherit; font-weight: 600; padding: .5rem .9rem; border-radius: 8px; border: 1px solid var(--linea);
    background: transparent; color: var(--texto); cursor: pointer; }
  button.fuerte { background: var(--acento); border-color: var(--acento); color: var(--sobre); }
  button:disabled { opacity: .5; cursor: default; }
  :focus-visible { outline: 3px solid var(--acento); outline-offset: 2px; }
  input[type=text] { font: inherit; padding: .5rem .6rem; border-radius: 8px; border: 1px solid var(--linea);
    background: var(--fondo); color: var(--texto); min-width: 0; flex: 1 1 9rem; }
  input[type=file] { font: inherit; font-size: .92rem; max-width: 100%; }
  input[type=file]::file-selector-button { font: inherit; font-weight: 600; padding: .4rem .8rem; margin-right: .6rem;
    border-radius: 8px; border: 1px solid var(--linea); background: var(--fondo); color: var(--texto); cursor: pointer; }
  .fila { display: flex; flex-wrap: wrap; gap: .5rem; align-items: center; }
  .producto { display: flex; gap: .75rem; align-items: center; padding: .55rem 0; border-top: 1px solid var(--linea); }
  .producto > div { flex: 1; } .producto button { width: 2.4rem; padding: .35rem 0; }
  .producto output { width: 1.5rem; text-align: center; font-weight: 600; }
  .pedido { border: 1px solid var(--linea); border-radius: 8px; padding: .75rem; margin-bottom: .6rem; }
  .codigo { font: 700 1.5rem/1.2 ui-monospace, monospace; letter-spacing: .12em; }
  .estado { font-weight: 600; color: var(--acento); }
  label { display: flex; gap: .5rem; align-items: baseline; margin-bottom: .4rem; }
  #error { background: var(--aviso); border-radius: 8px; padding: .7rem .9rem; margin-bottom: 1rem; }
  #registro { font: .85rem/1.6 ui-monospace, monospace; max-height: 16rem; overflow: auto; margin: 0; padding: 0; list-style: none; }
  #registro li { display: flex; gap: .75rem; } #registro b { min-width: 2.2rem; color: var(--acento); }
  #registro li.mal b { color: var(--mal); } #registro span { overflow-wrap: anywhere; }
  [hidden] { display: none !important; }
</style>
</head>
<body>
<main>
  <header><h1>Simula una compra en AmaiCoin</h1><button id="terminar">Terminar y borrar todo</button></header>
  <p id="error" role="alert" hidden></p>

  <section class="hoja" id="paso1">
    <h2>1. Prepara la tienda</h2>
    <p>Ingresa con <b id="correoAdmin"></b>, la cuenta del administrador. Se crean una escuela, un carrito con cuatro
      productos y el turno de hoy, y se abre la caja.</p>
  </section>
  <section class="hoja" id="paso2" hidden>
    <h2>2. Regístrate como estudiante</h2>
    <div id="pideCuenta">
      <p>Ingresa con <b>otra</b> cuenta de Google, por ejemplo la tuya personal. La API creará tu cuenta de estudiante.</p>
      <p class="suave">Si Google dice que el acceso está bloqueado, agrega ese correo en Google Cloud → Google Auth Platform →
        Público → Usuarios de prueba, y vuelve a intentarlo.</p>
    </div>
    <div id="cuenta" hidden></div>
  </section>
  <div id="google"></div>

  <div id="paso3" class="dos" hidden>
    <section class="hoja">
      <h2>Estudiante: <span id="nombre"></span></h2>
      <p class="suave" id="saldo"></p>
      <div id="productos"></div>
      <h3>Cómo pagas</h3>
      <label><input type="radio" name="pago" value="CASH" checked> Efectivo al retirar</label>
      <label><input type="radio" name="pago" value="DEUNA"> DeUna, con la captura del pago</label>
      <div id="conCaptura" hidden>
        <p class="suave">Si no eliges una imagen, se envía una inventada. No subas un comprobante real.</p>
        <p><input type="file" id="captura" accept="image/png,image/jpeg,image/webp" aria-label="Captura del pago"></p>
      </div>
      <button class="fuerte" id="pedir" disabled>Pedir</button>
      <h3>Mis pedidos</h3>
      <div id="pedidos"></div>
    </section>
    <section class="hoja">
      <h2>Mostrador: administrador</h2>
      <p class="suave">Aquí ves lo que haría la otra persona con tu pedido.</p>
      <h3>Pagos con DeUna por aprobar</h3>
      <div id="pagos"></div>
      <h3>Entregar un pedido</h3>
      <form class="fila" id="buscar">
        <input type="text" id="codigo" placeholder="Código del estudiante" aria-label="Código del estudiante" autocomplete="off" required>
        <button>Buscar</button>
      </form>
      <div id="entrega" style="margin-top:.75rem"></div>
    </section>
  </div>

  <section class="hoja">
    <h2>Lo que la página le pide a tu API</h2>
    <ul id="registro"><li class="suave">Todavía nada.</li></ul>
  </section>
</main>
<script>
const CLIENTE = __CLIENTE__, CORREO = __CORREO__;
const $ = id => document.getElementById(id);
const crear = (etiqueta, datos = {}, ...hijos) => {
  const e = Object.assign(document.createElement(etiqueta), datos);
  e.append(...hijos);
  return e;
};
const dolares = n => '$' + Number(n).toFixed(2).replace('.', ',');
const ESTADOS = { PENDING_CASH: 'Por pagar al retirar', PENDING_VERIFICATION: 'Esperando que aprueben el pago',
  VERIFIED: 'Pagado, listo para retirar', DELIVERED: 'Entregado', CANCELLED: 'Anulado', ABANDONED: 'No retirado' };
const PRODUCTOS = [['Agua sin gas', 0.75, 0.30], ['Jugo de mora', 1.00, 0.45], ['Sánduche de queso', 1.50, 0.80], ['Galletas', 0.50, 0.25]];
let admin, estudiante, turno, escuela, catalogo = [], carrito = {}, intento = crypto.randomUUID();

function avisar(texto) { $('error').hidden = !texto; $('error').textContent = texto || ''; }

async function api(quien, metodo, ruta, datos) {
  const cabeceras = {};
  if (quien) cabeceras.Authorization = 'Bearer ' + quien.accessToken;
  if (datos && !(datos instanceof FormData)) { cabeceras['Content-Type'] = 'application/json'; datos = JSON.stringify(datos); }
  const r = await fetch(ruta, { method: metodo, headers: cabeceras, body: datos });
  const texto = await r.text();
  let cuerpo = null;
  try { cuerpo = texto ? JSON.parse(texto) : null; } catch { }
  const rol = !quien ? 'sin sesión' : quien === admin ? 'administrador' : 'estudiante';
  if (!$('registro').querySelector('b')) $('registro').replaceChildren();
  $('registro').prepend(crear('li', { className: r.ok ? '' : 'mal' }, crear('b', {}, String(r.status)),
    crear('span', {}, `${metodo} ${ruta}  (${rol})${r.ok ? '' : '  ' + (cuerpo?.code || '')}`)));
  if (!r.ok) {
    const campos = (cuerpo?.errors || []).map(c => `${c.field}: ${c.message}`).join(', ');
    throw Object.assign(new Error((cuerpo?.detail || 'La API respondió ' + r.status) + (campos ? ` (${campos})` : '')), { codigo: cuerpo?.code });
  }
  return cuerpo;
}

/** Un botón que no se puede tocar dos veces mientras la API responde. */
function boton(texto, accion, fuerte) {
  const b = crear('button', { type: 'button', className: fuerte ? 'fuerte' : '' }, texto);
  b.onclick = () => hacer(b, accion);
  return b;
}
async function hacer(b, accion) {
  avisar(); b.disabled = true;
  try { await accion(); } catch (e) { avisar(e.message); window.scrollTo({ top: 0 }); } finally { b.disabled = false; }
}

async function alIngresar({ credential }) {
  avisar();
  $('google').hidden = true;
  try {
    const sesion = await api(null, 'POST', '/api/auth/google', { idToken: credential });
    if (!admin) {
      if (sesion.user.role !== 'ADMIN') throw new Error('Esa cuenta no es la del administrador. Ingresa con ' + CORREO + '.');
      admin = sesion;
      try { await prepararTienda(); } catch (e) { admin = null; throw e; }
      $('paso1').querySelector('p').textContent = 'Lista: Escuela de prueba, Carrito 1, cuatro productos con 20 unidades y la caja abierta.';
      $('paso2').hidden = false;
      $('google').hidden = false;
    } else {
      if (sesion.user.role !== 'STUDENT') throw new Error('Esa es la cuenta del administrador. Elige otra cuenta de Google.');
      estudiante = sesion;
      await mostrarCuenta();
    }
  } catch (e) { avisar(e.message); if (!estudiante) $('google').hidden = false; }
}

async function prepararTienda() {
  const hoy = new Date(new Intl.DateTimeFormat('en-CA', { timeZone: 'America/Guayaquil' }).format() + 'T00:00:00Z');
  escuela = (await api(admin, 'POST', '/api/admin/locations', { name: 'Escuela de prueba', address: 'Ibarra', active: true })).id;
  const carro = (await api(admin, 'POST', '/api/admin/carts', { name: 'Carrito 1', active: true })).id;
  const franja = await api(admin, 'POST', '/api/admin/schedules', { cartId: carro, locationId: escuela, slotName: 'Recreo',
    dayOfWeek: hoy.getUTCDay() || 7, startTime: '00:00', endTime: '23:59:59', active: true });
  for (const [name, price, unitCost] of PRODUCTOS) {
    const p = await api(admin, 'POST', '/api/admin/products', { name, type: 'PHYSICAL', price, unitCost });
    await api(admin, 'POST', '/api/admin/inventory/movements',
      { cartId: carro, productId: p.id, delta: 20, reason: 'RESTOCK', note: 'Simulación', requestKey: crypto.randomUUID() });
  }
  await api(admin, 'POST', '/api/admin/cash-sessions', { scheduleId: franja.id, openingAmount: 10 });
}

async function mostrarCuenta() {
  $('pideCuenta').hidden = true;
  const perfil = await api(estudiante, 'GET', '/api/account/profile');
  const textos = await api(estudiante, 'GET', '/api/student/consents');
  const caja = $('cuenta');
  caja.hidden = false;
  caja.replaceChildren(crear('p', {}, 'Tu cuenta de estudiante quedó creada: ', crear('b', {}, perfil.fullName), ' · ' + perfil.email));
  const casillas = textos.map(t => {
    const c = crear('input', { type: 'checkbox' });
    caja.append(crear('label', {}, c, t.title));
    return c;
  });
  const b = boton('Aceptar y entrar a la tienda', async () => {
    if (casillas.some(c => !c.checked)) throw new Error('Marca la casilla para continuar: sin eso la API no deja pedir.');
    for (const t of textos) await api(estudiante, 'PUT', '/api/student/consents/' + encodeURIComponent(t.code));
    const turnos = await api(null, 'GET', `/api/public/locations/${escuela}/turns`);
    turno = turnos[0];
    if (!turno) throw new Error('No hay un turno abierto. Si es casi medianoche, vuelve a empezar en unos minutos.');
    caja.replaceChildren(crear('p', { style: 'margin:0' }, 'Listo: ', crear('b', {}, perfil.fullName), ' · ' + perfil.email));
    $('nombre').textContent = perfil.fullName;
    $('paso3').hidden = false;
    await actualizar();
  }, true);
  caja.append(b);
}

async function actualizar() {
  catalogo = await api(estudiante, 'GET', '/api/student/catalog?locationId=' + escuela);
  const [mios, billetera, porAprobar] = [await api(estudiante, 'GET', '/api/student/orders'),
    await api(estudiante, 'GET', '/api/student/wallet'), await api(admin, 'GET', '/api/admin/payments')];
  $('saldo').textContent = `${turno.slotName} de hoy · Tienes ${Number(billetera.balance).toFixed(4).replace('.', ',')} ${billetera.coinName}`;
  pintarProductos();
  $('pedidos').replaceChildren(...(mios.items.length ? mios.items.map(pintarPedido) : [crear('p', { className: 'suave' }, 'Aún no pides nada.')]));
  $('pagos').replaceChildren(...(porAprobar.items.length ? porAprobar.items.map(pintarPago) : [crear('p', { className: 'suave' }, 'No hay pagos por revisar.')]));
}

function pintarProductos() {
  $('productos').replaceChildren(...catalogo.map(p => {
    const cuantos = crear('output', {}, String(carrito[p.productId] || 0));
    const cambiar = n => () => {
      carrito[p.productId] = Math.min(p.reservableUnits, Math.max(0, (carrito[p.productId] || 0) + n));
      cuantos.value = carrito[p.productId];
      intento = crypto.randomUUID();
      pintarTotal();
    };
    return crear('div', { className: 'producto' },
      crear('div', {}, crear('b', {}, p.productName), crear('br'), crear('span', { className: 'suave' }, `${dolares(p.price)} · quedan ${p.availableStock}, puedes apartar ${p.reservableUnits}`)),
      crear('button', { type: 'button', ariaLabel: 'Quitar ' + p.productName, onclick: cambiar(-1) }, '−'), cuantos,
      crear('button', { type: 'button', ariaLabel: 'Agregar ' + p.productName, onclick: cambiar(1) }, '+'));
  }));
  pintarTotal();
}
const elegidos = () => catalogo.filter(p => carrito[p.productId] > 0);
function pintarTotal() {
  const total = elegidos().reduce((s, p) => s + p.price * carrito[p.productId], 0);
  $('pedir').disabled = !total;
  $('pedir').textContent = total ? 'Pedir ' + dolares(total) : 'Elige un producto';
}

function pintarPedido(o) {
  const abierto = ['PENDING_CASH', 'PENDING_VERIFICATION', 'VERIFIED'].includes(o.status);
  const caja = crear('div', { className: 'pedido' }, crear('div', { className: 'estado' }, ESTADOS[o.status] || o.status),
    crear('div', {}, `${o.orderCode} · ${o.items.map(i => i.quantity + ' ' + i.productName).join(', ')} · ${dolares(o.totalAmount)}`));
  if (abierto) {
    caja.append(crear('p', { className: 'suave', style: 'margin:.5rem 0 0' }, 'Tu código para retirar:'), crear('div', { className: 'codigo' }, o.pickupCode));
    if (o.status === 'PENDING_CASH') caja.append(boton('Anular', async () => {
      await api(estudiante, 'POST', `/api/student/orders/${o.id}/cancel`);
      $('entrega').replaceChildren();
      await actualizar();
    }));
  }
  return caja;
}

function pintarPago(p) {
  const numero = crear('input', { type: 'text', ariaLabel: 'Número de transacción', value: p.claimedReference });
  const foto = crear('div');
  return crear('div', { className: 'pedido' }, crear('div', {}, crear('b', {}, `${p.orderCode} · ${dolares(p.totalAmount)}`), ' · ' + p.customerName),
    crear('p', { className: 'suave' }, 'Busca ese número en los movimientos de DeUna y compáralo con la captura. Aquí ya está el que envió el cliente.'),
    crear('div', { className: 'fila' }, numero,
      boton('Ver captura', async () => {
        const { url } = await api(admin, 'GET', `/api/admin/payments/${p.orderId}/receipt`);
        foto.replaceChildren(crear('img', { src: url, alt: 'Captura del pago', style: 'max-width:100%;max-height:20rem;display:block;margin-top:.6rem' }));
      }),
      boton('Aprobar pago', async () => {
        const validar = confirmed => api(admin, 'POST', `/api/admin/payments/${p.orderId}/validate`, { reference: numero.value.trim(), confirmed });
        await validar(false).catch(e => {                       // AP021: ese número no es el que escribió el cliente, o lo dice otro pedido
          if (e.codigo === 'AP021' && confirm(e.message)) return validar(true);
          throw e;
        });
        await actualizar();
      }, true),
      boton('Rechazar', async () => {
        await api(admin, 'POST', `/api/admin/payments/${p.orderId}/reject`, { fake: false });
        await actualizar();
      })), foto);
}

/** La imagen que se envía si no eliges una. Cada una es distinta: la base rechaza dos capturas iguales. */
function capturaInventada() {
  const c = crear('canvas', { width: 480, height: 640 }), x = c.getContext('2d');
  x.fillStyle = '#eef2ee'; x.fillRect(0, 0, 480, 640);
  x.fillStyle = '#1b241e'; x.font = 'bold 30px sans-serif'; x.fillText('Captura de prueba', 40, 90);
  x.font = '22px sans-serif'; x.fillText('No es un pago real', 40, 135);
  x.fillText($('pedir').textContent.replace('Pedir', 'Monto:'), 40, 210); x.fillText(new Date().toLocaleString('es-EC'), 40, 250);
  x.font = '15px monospace'; x.fillText(crypto.randomUUID(), 40, 600);
  return new Promise(listo => c.toBlob(listo, 'image/png'));
}

$('pedir').onclick = () => hacer($('pedir'), async () => {
  const paymentMethod = document.querySelector('[name=pago]:checked').value;
  const pedido = { paymentMethod, requestKey: intento, scheduleId: turno.scheduleId, serviceDate: turno.serviceDate,
    items: elegidos().map(p => ({ productId: p.productId, quantity: carrito[p.productId], unitPrice: p.price })) };
  const hecho = await api(estudiante, 'POST', '/api/student/orders', pedido);
  if (paymentMethod === 'DEUNA') {
    // Primero se aparta; aquí la app muestra a dónde transferir, y después se envía la captura.
    const envio = new FormData();
    const reference = 'PRUEBA' + Math.floor(1e7 + Math.random() * 9e7);
    envio.append('data', new Blob([JSON.stringify({ reference })], { type: 'application/json' }));
    envio.append('receipt', $('captura').files[0] || await capturaInventada(), 'captura.png');
    await api(estudiante, 'POST', `/api/student/orders/${hecho.id}/receipt`, envio);
  }
  carrito = {}; intento = crypto.randomUUID(); $('captura').value = '';
  await actualizar();
}).then(pintarTotal);

document.querySelectorAll('[name=pago]').forEach(r => r.onchange = () => {
  $('conCaptura').hidden = r.value !== 'DEUNA'; intento = crypto.randomUUID();
});

$('buscar').onsubmit = evento => {
  evento.preventDefault();
  hacer(evento.submitter || $('buscar').querySelector('button'), async () => {
    const code = $('codigo').value.trim();
    const [o] = await api(admin, 'POST', '/api/vendor/orders/search', { code });
    if (!o) { $('entrega').replaceChildren(crear('p', {}, 'Ningún pedido listo para entregar tiene ese código. Si pagó con DeUna, primero aprueba el pago.')); return; }
    const cobrar = Number(o.amountToCollect) > 0;
    $('entrega').replaceChildren(crear('div', { className: 'pedido' }, crear('b', {}, `${o.orderCode} · ${o.customerName}`),
      crear('p', {}, o.itemsSummary), crear('p', { className: 'estado' }, cobrar ? 'Cobra ' + dolares(o.amountToCollect) + ' en efectivo' : 'Ya está pagado'),
      boton(cobrar ? 'Cobrar y entregar' : 'Entregar', async () => {
        await api(admin, 'POST', `/api/vendor/orders/${o.orderId}/dispatch`, { code });
        $('codigo').value = '';
        $('entrega').replaceChildren(crear('p', { className: 'estado' }, `${o.orderCode} entregado. Mira el estado y las monedas del estudiante.`));
        await actualizar();
      }, true)));
  });
};

$('terminar').onclick = async () => {
  $('terminar').disabled = true;
  await fetch('/terminar', { method: 'POST' }).catch(() => { });
  document.querySelector('main').replaceChildren(crear('h1', {}, 'Simulación terminada'),
    crear('p', {}, 'La base de prueba y las capturas se están borrando. Ya puedes cerrar esta página.'));
};

$('correoAdmin').textContent = CORREO;
function mostrarGoogle() {
  google.accounts.id.initialize({ client_id: CLIENTE, callback: alIngresar });
  google.accounts.id.renderButton($('google'), { theme: 'outline', size: 'large', locale: 'es' });
}
</script>
<script src="https://accounts.google.com/gsi/client?hl=es" async onload="mostrarGoogle()"
  onerror="avisar('No se pudo cargar el botón de Google. Revisa tu conexión y recarga la página.')"></script>
</body>
</html>
"""


def salir(texto):
    sys.exit("\n" + texto)


def ejecutar(*orden, **opciones):
    return subprocess.run(orden, capture_output=True, text=True, **opciones)


def psql(sql, base=BASE):
    hecho = ejecutar("docker", "exec", "-i", CONTENEDOR, "psql", "-U", "postgres", "-d", base, "-qAtX",
                     "-v", "ON_ERROR_STOP=1", input=sql)
    if hecho.returncode:
        raise RuntimeError(hecho.stderr.strip())
    return hecho.stdout.strip()


def leer_env():
    if not Path(".env").is_file() or not Path("mvnw").is_file():
        salir("Ejecuta esto en la carpeta del backend, donde está el .env:\n  cd ~/Documentos/amaicoin-backend")
    datos = {}
    for linea in Path(".env").read_text(encoding="utf-8").splitlines():
        partes = re.match(r"\s*(?:export\s+)?(\w+)=(.*)$", linea)
        if partes:
            valor = partes[2].strip()
            if len(valor) > 1 and valor[0] == valor[-1] and valor[0] in "\"'":
                valor = valor[1:-1]
            datos[partes[1]] = valor
    faltan = [c for c in ("GOOGLE_CLIENT_ID", "ADMIN_EMAIL", "CLOUDINARY_URL") if not datos.get(c)]
    if faltan:
        salir("Falta completar en el .env: " + ", ".join(faltan))
    if not re.fullmatch(r"cloudinary://[\w-]+:[\w-]+@[\w-]+", datos["CLOUDINARY_URL"]):
        salir("CLOUDINARY_URL debe ser cloudinary://API_KEY:API_SECRET@CLOUD_NAME, sin < >")
    return datos


def ocupado(puerto):
    with socket.socket() as s:
        s.settimeout(1)
        return s.connect_ex(("127.0.0.1", puerto)) == 0


def preparar_base():
    if not shutil.which("docker"):
        salir("No encuentro Docker.")
    estado = ejecutar("docker", "inspect", "-f", "{{.State.Running}}", CONTENEDOR)
    if estado.returncode:
        salir(f"No existe el contenedor {CONTENEDOR}: es el que creamos para tu base local.")
    if estado.stdout.strip() != "true":
        ejecutar("docker", "start", CONTENEDOR)
    for _ in range(40):
        if ejecutar("docker", "exec", CONTENEDOR, "pg_isready", "-h", "127.0.0.1", "-U", "postgres").returncode == 0:
            break
        time.sleep(1)
    else:
        salir("La base no terminó de encender.")
    psql(f"DROP DATABASE IF EXISTS {BASE} WITH (FORCE);", "postgres")
    psql(f"CREATE DATABASE {BASE};", "postgres")


def compilar():
    """Usa el .jar que dejó «./mvnw clean verify»; si el código es más nuevo, lo arma otra vez."""
    armados = [j for j in Path("target").glob("amaicoin-backend-*.jar")]
    fuentes = [Path("pom.xml")] + [f for f in Path("src/main").rglob("*") if f.is_file()]
    if armados and armados[0].stat().st_mtime > max(f.stat().st_mtime for f in fuentes):
        return armados[0]
    print("  Armando el backend (solo la primera vez o si cambió el código)...")
    hecho = ejecutar("./mvnw", "-q", "-DskipTests", "package")
    if hecho.returncode:
        salir("No compiló:\n" + (hecho.stdout + hecho.stderr)[-1500:])
    return next(Path("target").glob("amaicoin-backend-*.jar"))


def encender(env, jar):
    propio = os.environ | env | {
        "SPRING_PROFILES_ACTIVE": "dev", "SERVER_PORT": str(PUERTO_API), "DB_NAME": BASE, "MAIL_ENABLED": "false",
        "JWT_TTL": "2h", "SCHEDULER_ENABLED": "false", "RATE_LIMIT_LOGINS": "100"}
    java = Path(os.environ["JAVA_HOME"], "bin", "java") if os.environ.get("JAVA_HOME") else "java"
    REGISTRO.parent.mkdir(exist_ok=True)
    proceso = subprocess.Popen([str(java), "-jar", str(jar)], env=propio, stdout=REGISTRO.open("w", encoding="utf-8"),
                               stderr=subprocess.STDOUT, start_new_session=True)
    for _ in range(180):
        if proceso.poll() is not None:
            break
        try:
            conexion = http.client.HTTPConnection("localhost", PUERTO_API, timeout=3)
            conexion.request("GET", "/actuator/health")
            if conexion.getresponse().status == 200:
                return proceso
        except OSError:
            pass
        time.sleep(1)
    if proceso.poll() is None:
        proceso.terminate()
    lineas = [l for l in REGISTRO.read_text(encoding="utf-8", errors="replace").splitlines() if l.strip()]
    salir("El backend no encendió. Lo último que dijo:\n" + "\n".join(lineas[-15:]))


def limpiar_cloudinary(url):
    """Borra de Cloudinary solo las capturas que subió esta simulación."""
    clave, secreto, nube = re.fullmatch(r"cloudinary://([\w-]+):([\w-]+)@([\w-]+)", url).groups()
    capturas = psql("SELECT receipt_image_url FROM orders WHERE receipt_image_url IS NOT NULL").splitlines()
    borradas = 0
    for direccion in capturas:
        partes = re.fullmatch(r"https://res\.cloudinary\.com/[^/]+/image/(upload|authenticated)/v\d+/(.+)\.\w+", direccion)
        if not partes:
            continue
        campos = {"invalidate": "true", "public_id": partes[2], "timestamp": str(int(time.time())), "type": partes[1]}
        firma = "&".join(f"{c}={v}" for c, v in sorted(campos.items())) + secreto
        campos |= {"api_key": clave, "signature": hashlib.sha1(firma.encode()).hexdigest()}
        try:
            with urllib.request.urlopen(f"https://api.cloudinary.com/v1_1/{nube}/image/destroy",
                                        urllib.parse.urlencode(campos).encode(), timeout=30) as respuesta:
                borradas += json.load(respuesta).get("result") == "ok"
        except (OSError, ValueError):
            pass
    if capturas:
        print(f"  Capturas borradas de Cloudinary: {borradas} de {len(capturas)}")


def servir(env):
    """La página y un puente a la API: así el navegador habla con un solo origen, el que conoce Google."""
    terminar = threading.Event()
    pagina = (PAGINA.replace("__CLIENTE__", json.dumps(env["GOOGLE_CLIENT_ID"]))
              .replace("__CORREO__", json.dumps(env["ADMIN_EMAIL"]))).encode()

    class Puente(BaseHTTPRequestHandler):
        def responder(self, estado, tipo, contenido):
            self.send_response(estado)
            if tipo:
                self.send_header("Content-Type", tipo)
            self.send_header("Content-Length", str(len(contenido)))
            self.send_header("Cache-Control", "no-store")
            self.send_header("Referrer-Policy", "no-referrer-when-downgrade")
            self.send_header("Cross-Origin-Opener-Policy", "same-origin-allow-popups")
            self.end_headers()
            self.wfile.write(contenido)

        def atender(self):
            cuerpo = self.rfile.read(int(self.headers.get("Content-Length") or 0))
            propio = f"http://localhost:{PUERTO_PAGINA}"
            if self.headers.get("Host") != propio[7:] or self.headers.get("Origin", propio) != propio:
                return self.responder(403, "text/plain", b"")          # otra página del navegador no puede usar el puente
            if self.path == "/terminar" and self.command == "POST":
                self.responder(204, None, b"")
                return terminar.set()
            if not self.path.startswith("/api/"):
                es_pagina = self.path.split("?")[0] == "/"
                return self.responder(200 if es_pagina else 404, "text/html; charset=utf-8", pagina if es_pagina else b"")
            cabeceras = {c: self.headers[c] for c in ("Authorization", "Content-Type") if self.headers.get(c)}
            conexion = http.client.HTTPConnection("localhost", PUERTO_API, timeout=60)
            try:
                conexion.request(self.command, self.path, body=cuerpo or None, headers=cabeceras)
                respuesta = conexion.getresponse()
                self.responder(respuesta.status, respuesta.headers.get("Content-Type"), respuesta.read())
            except OSError:
                self.responder(502, "application/json", json.dumps(
                    {"code": "BACKEND", "detail": "El backend no respondió: revisa la terminal"}).encode())
            finally:
                conexion.close()

        do_GET = do_POST = do_PUT = do_DELETE = atender

        def log_message(self, *_):
            pass

    servidor = ThreadingHTTPServer(("127.0.0.1", PUERTO_PAGINA), Puente)
    threading.Thread(target=servidor.serve_forever, daemon=True).start()
    print(f"\n→ Abre http://localhost:{PUERTO_PAGINA} y sigue los pasos."
          "\n  Para terminar: el botón «Terminar y borrar todo» de la página, o Ctrl+C aquí.")
    webbrowser.open(f"http://localhost:{PUERTO_PAGINA}")
    try:
        while not terminar.wait(1):
            pass
    except KeyboardInterrupt:
        pass
    time.sleep(0.5)
    servidor.shutdown()
    servidor.server_close()


def principal():
    env = leer_env()
    for aviso in (signal.SIGTERM, signal.SIGHUP):               # cerrar la terminal también limpia
        signal.signal(aviso, signal.default_int_handler)
    for puerto in (PUERTO_PAGINA, PUERTO_API):
        if ocupado(puerto):
            salir(f"El puerto {puerto} está ocupado, quizá por otra prueba. Ciérrala con Ctrl+C y repite.")
    print("Preparando:")
    jar = compilar()
    preparar_base()
    print("  Base aparte lista. Encendiendo el backend...")
    proceso = encender(env, jar)
    # Aquí nadie quiere esperar 2 minutos para aprobar el pago: la captura llega directo a la cola.
    psql("UPDATE app_settings SET value = '0' WHERE key = 'receipt_retry_minutes'")
    try:
        servir(env)
        print("\nLimpiando:")
        limpiar_cloudinary(env["CLOUDINARY_URL"])
    finally:
        os.killpg(proceso.pid, signal.SIGTERM)
        try:
            proceso.wait(30)
        except subprocess.TimeoutExpired:
            proceso.kill()
        psql(f"DROP DATABASE IF EXISTS {BASE} WITH (FORCE);", "postgres")
        print("  Base de la simulación borrada.")


if __name__ == "__main__":
    try:
        principal()
    except KeyboardInterrupt:
        print("\nCancelado.")
