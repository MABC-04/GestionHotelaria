import { expect, type Locator, type Page, test } from '@playwright/test';

const HABITACION_ID = '00000000-0000-0000-0000-000000000204';
const HABITACION_NUMERO = '202';
const ENTRADA = '2026-01-05';
const SALIDA = '2026-01-06';

async function iniciarSesion(page: Page, usuario: string, clave: string): Promise<void> {
  await page.goto('/login');
  await page.getByLabel('Usuario').fill(usuario);
  await page.getByLabel('Contraseña').fill(clave);
  await page.getByRole('button', { name: 'Entrar' }).click();
  await expect(page).toHaveURL(/\/reservas$/);
}

function tarjeta(page: Page, etiqueta: string): Locator {
  return page.locator('app-tarjeta-dato').filter({ hasText: etiqueta });
}

async function leerSaldo(page: Page): Promise<number> {
  const texto = await tarjeta(page, 'Saldo').locator('strong').innerText();
  return Number(texto.trim().replace(',', '.'));
}

test('flujo hotelero completo y actualización de recepción por housekeeping', async ({ page, context }) => {
  const usuario = process.env['PMS_E2E_USUARIO'];
  const clave = process.env['PMS_E2E_CLAVE'];
  const faltantes = [
    !usuario && 'PMS_E2E_USUARIO',
    !clave && 'PMS_E2E_CLAVE',
  ].filter(Boolean);

  expect(
    faltantes,
    `Faltan credenciales E2E obligatorias: ${faltantes.join(', ')}`,
  ).toEqual([]);

  await iniciarSesion(page, usuario!, clave!);
  await page.goto(
    `/reservas/nueva?habitacion=${HABITACION_ID}` +
      `&numero=${HABITACION_NUMERO}&desde=${ENTRADA}&hasta=${SALIDA}`,
  );

  await expect(page.getByRole('heading', { name: 'Nueva reserva' })).toBeVisible();
  await expect(page.getByLabel('Entrada')).toHaveValue(ENTRADA);
  await expect(page.getByLabel('Salida')).toHaveValue(SALIDA);
  await expect(page.getByLabel('Garantía')).toHaveValue('TARJETA');
  await page.locator('form').getByRole('button', { name: 'Confirmar reserva' }).click();

  await expect(page).toHaveURL(/\/reservas\/[0-9a-f-]+$/i);
  await expect(page.getByText('PENDIENTE', { exact: true })).toBeVisible();
  await page.getByRole('button', { name: 'Confirmar reserva' }).click();
  await expect(page.getByText('CONFIRMADA', { exact: true })).toBeVisible();

  await page
    .getByLabel('Motivo de llegada anticipada')
    .fill('Llegada anticipada autorizada para aceptación E2E');
  await page.getByRole('button', { name: 'Registrar check-in' }).click();

  await expect(page).toHaveURL(/\/estancias\/[0-9a-f-]+(?:\?.*)?$/i);
  const urlEstancia = page.url();
  await expect(tarjeta(page, 'Reserva')).toContainText('EN_CASA');
  await expect(tarjeta(page, 'Habitación')).toContainText('OCUPADA');
  await expect(tarjeta(page, 'Folio')).toContainText('ABIERTO');

  const saldoInicial = await leerSaldo(page);
  expect(saldoInicial, 'El saldo inicial visible debe ser positivo').toBeGreaterThan(0);

  const formularioCargo = page.getByRole('heading', { name: 'Registrar cargo' }).locator('..');
  await formularioCargo.getByLabel('Concepto').fill('Lavandería E2E');
  await formularioCargo.getByLabel('Monto').fill('12.50');
  await formularioCargo.getByRole('button', { name: 'Registrar cargo' }).click();
  await expect(page.getByText('Cargo registrado.', { exact: true })).toBeVisible();
  await expect
    .poll(() => leerSaldo(page), {
      message: 'El saldo autoritativo debe incorporar el cargo adicional',
    })
    .toBeCloseTo(saldoInicial + 12.5, 2);

  const saldoTotal = await leerSaldo(page);
  const formularioPago = page.getByRole('heading', { name: 'Registrar pago' }).locator('..');
  await formularioPago.getByLabel('Método').selectOption('TARJETA');
  await formularioPago.getByLabel('Monto', { exact: true }).fill(saldoTotal.toFixed(2));
  await formularioPago.getByLabel('Referencia').fill('E2E-POS');
  await formularioPago.getByRole('button', { name: 'Registrar pago' }).click();
  await expect(page.getByText('Pago registrado.', { exact: true })).toBeVisible();
  await expect.poll(() => leerSaldo(page)).toBe(0);

  await page.getByLabel('Motivo de salida tardía (opcional)').fill('Salida tardía autorizada para aceptación E2E');
  await page.getByRole('button', { name: 'Registrar check-out' }).click();
  await expect(page.getByText('Check-out registrado.', { exact: true })).toBeVisible();
  await expect(tarjeta(page, 'Reserva')).toContainText('FINALIZADA');
  await expect(tarjeta(page, 'Habitación')).toContainText('SUCIA');
  await expect(tarjeta(page, 'Folio')).toContainText('CERRADO');
  await page.getByRole('button', { name: 'Ver comprobante interno' }).click();
  await expect(page.getByLabel('Comprobante interno')).toContainText('No fiscal');

  await page.goto('/limpieza');
  const tarea = page.locator('article').filter({ hasText: `Habitación ${HABITACION_NUMERO}` });
  await expect(tarea).toContainText('SUCIA');
  await tarea.getByRole('button', { name: 'Iniciar limpieza' }).click();
  await expect(tarea).toContainText('EN_LIMPIEZA');
  await tarea.getByRole('button', { name: 'Marcar limpia' }).click();
  await expect(tarea).toContainText('LIMPIA');

  const recepcion = await context.newPage();
  await iniciarSesion(recepcion, usuario!, clave!);
  await recepcion.goto(urlEstancia);
  await expect(tarjeta(recepcion, 'Habitación')).toContainText('LIMPIA');

  const inicioHu15 = Date.now();
  await tarea.getByRole('button', { name: 'Marcar inspeccionada' }).click();
  await expect(tarea).toContainText('INSPECCIONADA');
  await expect(tarjeta(recepcion, 'Habitación')).toContainText('INSPECCIONADA', { timeout: 5_000 });
  expect(Date.now() - inicioHu15, 'HU-15 debe propagarse en menos de cinco segundos').toBeLessThan(5_000);
});
