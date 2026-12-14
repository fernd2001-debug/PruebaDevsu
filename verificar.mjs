import { readFileSync } from 'node:fs'
import assert from 'node:assert/strict'
import { setTimeout as esperar } from 'node:timers/promises'

const coleccion = JSON.parse(readFileSync(new URL('./Banco.postman_collection.json', import.meta.url)))
const variables = Object.fromEntries(coleccion.variable.map(v => [v.key, v.value]))
variables.clientes = process.env.CLIENTES_URL || variables.clientes
variables.cuentas = process.env.CUENTAS_URL || variables.cuentas
const sustituir = texto => texto.replace(/{{(\w+)}}/g, (_, clave) => variables[clave])
const solicitar = (url, opciones) => fetch(url, { ...opciones, signal: AbortSignal.timeout(10000) })

for (const servicio of ['clientes', 'cuentas']) {
  const url = variables[servicio] + '/api/' + servicio
  for (let intento = 0; intento < 90; intento++) {
    const respuesta = await solicitar(url).catch(() => null)
    await respuesta?.body?.cancel()
    if (respuesta?.ok) break
    if (intento === 89) throw new Error('Servicio sin respuesta en ' + url)
    await esperar(1000)
  }
}

const saldos = { '478758': 1425, '225487': 700, '495878': 150, '496825': 0 }
let cliente = 0
for (const { name, request } of coleccion.item) {
  const url = sustituir(request.url)
  const { method } = request
  const opciones = {
    method, headers: { 'Content-Type': 'application/json' },
    body: request.body && sustituir(request.body.raw)
  }
  let respuesta = await solicitar(url, opciones)
  // Clientes puede responder 201 antes de que Cuentas reciba el alta.
  if (method === 'POST' && url.endsWith('/cuentas')) {
    for (let i = 0; respuesta.status === 404 && i < 10; i++) {
      await esperar(500)
      respuesta = await solicitar(url, opciones)
    }
  }
  const texto = await respuesta.text()
  console.log(name, respuesta.status)
  const esperado = name === 'Rechazar sobregiro' ? 422 :
    method === 'POST' ? 201 : method === 'DELETE' ? 204 : 200
  assert.equal(respuesta.status, esperado, name + ' ' + texto)
  if (esperado === 204) {
    assert.equal((await solicitar(url)).status, 404, 'El cliente eliminado aún es visible')
    continue
  }
  const datos = JSON.parse(texto)
  if (method === 'PUT') assert.equal(datos.direccion, 'Norte')
  if (method === 'PATCH') {
    const guardado = await (await solicitar(url)).json()
    for (const [campo, valor] of Object.entries(JSON.parse(opciones.body))) {
      assert.equal(guardado[campo], valor, name)
    }
    if (datos.estado === false) {
      await comprobar('Cuenta inactiva', 'movimientos', 409, { numeroCuenta: datos.numeroCuenta, valor: -1 })
    }
  }
  if (esperado === 201 && url.endsWith('/clientes')) {
    variables['id' + cliente++] = datos.clienteId
    assert.ok(datos.clienteId && !('claveHash' in datos) && !('contrasena' in datos))
  }
  if (esperado === 201 && url.endsWith('/cuentas')) {
    const cuenta = JSON.parse(opciones.body)
    assert.deepEqual(datos, { ...cuenta, saldoDisponible: cuenta.saldoInicial })
  }
  if (esperado === 201 && url.endsWith('/movimientos')) {
    variables.mov = datos.id
    assert.equal(datos.saldo, saldos[datos.numeroCuenta])
  }
  if (esperado === 422) assert.equal(datos.mensaje, 'Saldo no disponible')
  if (url.includes('/reportes?')) {
    assert.equal(datos.cliente, 'Marianela Montalvo')
    assert.deepEqual(datos.movimientos.map(m => [m.fecha, m.numeroCuenta, m.valor, m.saldo]), [
      ['2022-02-10', '225487', 600, 700], ['2022-02-08', '496825', -540, 0]
    ])
    assert.deepEqual(datos.cuentas.map(c => [c.numeroCuenta, c.tipoCuenta, c.saldoInicial, c.estado, c.saldoDisponible]), [
      ['225487', 'Corriente', 100, true, 700], ['496825', 'Ahorros', 540, true, 0]
    ])
    assert.ok(datos.cuentas.every(c => c.clienteId === variables.id1))
  }
}

async function comprobar(nombre, ruta, codigo, cuerpo, metodo = cuerpo ? 'POST' : 'GET') {
  const respuesta = await solicitar(variables.cuentas + '/api/' + ruta, {
    method: metodo, headers: { 'Content-Type': 'application/json' }, body: JSON.stringify(cuerpo)
  })
  const texto = await respuesta.text()
  assert.equal(respuesta.status, codigo, nombre + ' ' + texto)
  console.log(nombre, codigo)
  return JSON.parse(texto)
}

const informe = 'reportes?cliente=' + variables.id1 + '&fecha='
const dia = await comprobar('Un día', informe + '2022-02-08,2022-02-08', 200)
assert.deepEqual(dia.movimientos.map(m => m.valor), [-540])
assert.equal(dia.cuentas.length, 2)
await comprobar('Fechas invertidas', informe + '2022-02-10,2022-02-08', 400)
await comprobar('Duplicado', 'cuentas', 409, {
  clienteId: variables.id0, numeroCuenta: '225487', tipoCuenta: 'Ahorros', saldoInicial: 5, estado: true
})
for (const valor of [0, 0.001]) {
  await comprobar('Importe inválido ' + valor, 'movimientos', 400, { numeroCuenta: '225487', valor })
}
await comprobar('Fecha anterior', 'movimientos', 400,
  { numeroCuenta: '225487', valor: 1, fecha: '2022-02-09' })
const original = await comprobar('Cuenta intacta', 'cuentas/225487', 200)
assert.equal(original.clienteId, variables.id1)
assert.equal(original.saldoDisponible, 700)
assert.equal((await comprobar('Historial intacto', 'movimientos', 200)).length, 4)

if (process.argv.includes('--concurrencia')) {
  const retiro = () => solicitar(variables.cuentas + '/api/movimientos', {
    method: 'POST', headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ numeroCuenta: '585545', valor: -800 })
  })
  const respuestas = await Promise.all([retiro(), retiro()])
  assert.deepEqual(respuestas.map(r => r.status).sort(), [201, 422])
  assert.equal((await respuestas.find(r => r.status === 422).json()).mensaje, 'Saldo no disponible')
  const cuenta = await comprobar('Saldo tras dos retiros simultáneos', 'cuentas/585545', 200)
  assert.equal(cuenta.saldoDisponible, 200)
  const historial = await comprobar('Un solo retiro registrado', 'movimientos', 200)
  assert.deepEqual(historial.filter(m => m.numeroCuenta === '585545').map(m => m.valor), [-800])
  console.log('Un retiro aceptado y otro rechazado. Saldo final 200.')
}
