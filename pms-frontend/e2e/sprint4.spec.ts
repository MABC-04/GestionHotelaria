import { expect, type Browser, type Page, test } from '@playwright/test';

const RESERVA_PERFIL = '40000000-0000-0000-0000-000000000102';

function credencial(nombre: string): string {
  const valor = process.env[nombre];
  expect(valor, `Falta la variable de proceso ${nombre}`).toBeTruthy();
  return valor!;
}

async function iniciarSesion(page: Page, usuario: string, clave: string): Promise<void> {
  await page.goto('/login');
  await page.getByLabel('Usuario').fill(usuario);
  await page.getByLabel('Contraseña').fill(clave);
  await page.getByRole('button', { name: 'Entrar' }).click();
  await expect(page).toHaveURL(/\/reservas$/);
}

async function crearSesionRecepcion(browser: Browser, usuario: string, clave: string): Promise<Page> {
  const contexto = await browser.newContext();
  const page = await contexto.newPage();
  await iniciarSesion(page, usuario, clave);
  return page;
}

test.describe.serial('aceptación integral Sprint 4', () => {
  const administrador = credencial('PMS_E2E_USUARIO');
  const claveAdministrador = credencial('PMS_E2E_CLAVE');
  const claveTemporal = credencial('PMS_E2E_NUEVO_CLAVE');
  const usuarioTemporal = `recepcion_s4_${Date.now().toString(36)}`;

  test('HU-26 administra usuarios y revoca permisos de una sesión iniciada', async ({ page, browser }) => {
    await iniciarSesion(page, administrador, claveAdministrador);
    await page.goto('/roles');
    await expect(page.getByRole('heading', { name: 'Roles y usuarios' })).toBeVisible();

    const alta = page.locator('form.formulario-alta');
    await alta.locator('input[name=nombreUsuario]').fill(usuarioTemporal);
    await alta.locator('input[name=correo]').fill(`${usuarioTemporal}@example.test`);
    await alta.locator('select[name=rolId]').selectOption({ label: 'RECEPCION' });
    await alta.locator('input[name=contrasenaInicial]').fill(claveTemporal);
    await alta.getByRole('button', { name: 'Crear usuario' }).click();
    await expect(page.getByText(`Usuario «${usuarioTemporal}» creado.`)).toBeVisible();

    const recepcion = await crearSesionRecepcion(browser, usuarioTemporal, claveTemporal);
    await recepcion.goto('/reportes');
    await expect(recepcion.getByRole('heading', { name: 'Reportes' })).toBeVisible();
    await recepcion.goto('/roles');
    await expect(recepcion).toHaveURL('http://127.0.0.1:14200/');

    const rolRecepcion = page.locator('article.rol').filter({ hasText: 'RECEPCION' });
    await rolRecepcion.getByLabel('REPORTE_VER').uncheck();
    await rolRecepcion.getByRole('button', { name: 'Guardar permisos' }).click();
    await expect(page.getByText('Permisos de «RECEPCION» guardados.')).toBeVisible();

    const estadoRevocado = await recepcion.evaluate(async () => {
      const sesion = JSON.parse(sessionStorage.getItem('pms.sesion') ?? '{}');
      const respuesta = await fetch('/api/reportes/indicadores', {
        headers: { Authorization: `Bearer ${sesion.token}` },
      });
      return respuesta.status;
    });
    expect([401, 403], 'La sesión previa debe perder acceso inmediatamente').toContain(estadoRevocado);

    const permisosVigentes = await recepcion.evaluate(async () => {
      const sesion = JSON.parse(sessionStorage.getItem('pms.sesion') ?? '{}');
      const respuesta = await fetch('/api/auth/sesion', {
        headers: { Authorization: `Bearer ${sesion.token}` },
      });
      return (await respuesta.json()).permisos as string[];
    });
    expect(permisosVigentes).not.toContain('REPORTE_VER');
    await recepcion.context().close();
  });

  test('HU-09 consulta historial real y actualiza notas y preferencias', async ({ page }) => {
    await iniciarSesion(page, administrador, claveAdministrador);
    await page.goto(`/reservas/${RESERVA_PERFIL}`);

    const perfil = page.locator('section.perfil-huesped');
    await expect(perfil).toContainText('Ana Torres');
    await expect(perfil).toContainText('Historial real de estancias');
    await expect(perfil).toContainText('S4HIST01');
    await expect(perfil).not.toContainText('S4CURR01');

    await perfil.getByLabel('Preferencias').fill('Piso alto y habitación tranquila');
    await perfil.getByLabel('Notas operativas').fill('Llegada prevista a las 20:00');
    await perfil.getByRole('button', { name: 'Guardar perfil' }).click();
    await expect(page.getByText('Notas y preferencias actualizadas.')).toBeVisible();
    await expect(perfil.getByLabel('Preferencias')).toHaveValue('Piso alto y habitación tranquila');
    await expect(perfil.getByLabel('Notas operativas')).toHaveValue('Llegada prevista a las 20:00');
  });

  test('HU-27 filtra y pagina la bitácora', async ({ page }) => {
    await iniciarSesion(page, administrador, claveAdministrador);
    await page.goto('/bitacora');

    await page.getByLabel('Entidad').fill('huesped');
    await page.getByLabel('Actor').fill(administrador);
    await page.getByLabel('Acción').fill('MODIFICAR');
    await page.getByLabel('Resultados por página').selectOption('10');
    await page.getByRole('button', { name: 'Filtrar' }).click();

    const paginacion = page.getByRole('navigation', { name: 'Paginación de la bitácora' });
    await expect(paginacion).toContainText('Página 1 de 2');
    await expect(page.locator('tbody tr')).toHaveCount(10);
    await expect(page.getByText('[REDACTADO]').first()).toBeVisible();
    await paginacion.getByRole('button', { name: 'Siguiente' }).click();
    await expect(paginacion).toContainText('Página 2 de 2');
    await expect(page.locator('tbody tr')).toHaveCount(4);
  });

  test('HU-30 muestra métricas y tendencias controladas', async ({ page }) => {
    await iniciarSesion(page, administrador, claveAdministrador);
    await page.goto('/reportes');

    await page.getByLabel('Desde inclusive (opcional)').fill('2026-09-01');
    await page.getByLabel('Hasta exclusiva (opcional)').fill('2026-09-04');
    await page.getByRole('button', { name: 'Consultar' }).click();

    await expect(page.locator('app-tarjeta-dato').filter({ hasText: 'Ocupación total' })).toContainText('33.30 %');
    await expect(page.locator('app-tarjeta-dato').filter({ hasText: 'ADR total' })).toContainText('95.00 USD');
    await expect(page.locator('app-tarjeta-dato').filter({ hasText: 'RevPAR total' })).toContainText('31.67 USD');
    await expect(page.locator('app-tarjeta-dato').filter({ hasText: 'Ingreso alojamiento real' })).toContainText('180.00 USD');
    await expect(page.locator('app-tarjeta-dato').filter({ hasText: 'Ingreso alojamiento proyectado' })).toContainText('200.00 USD');
    await expect(page.locator('app-tarjeta-dato').filter({ hasText: 'Cancelaciones' })).toContainText('1');
    await expect(page.locator('.tendencia-lista .punto-tendencia')).toHaveCount(3);
    await expect(page.getByText('Las habitaciones fuera de servicio se excluyen según su estado actual')).toBeVisible();
  });
});
