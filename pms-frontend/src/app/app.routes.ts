import { Routes } from '@angular/router';

import { autenticadoGuard, permisoGuard } from './auth.guard';
import { RolesComponent } from './administracion/roles.component';
import { BitacoraComponent } from './bitacora/bitacora.component';
import { ReportesComponent } from './reportes/reportes.component';
import { DisponibilidadComponent } from './disponibilidad/disponibilidad.component';
import { LoginComponent } from './login/login.component';
import { PreRegistroListaComponent } from './pre-registros/pre-registro-lista.component';
import { PreRegistroPublicoComponent } from './publico/pre-registro-publico.component';
import { ReservaPublicaComponent } from './publico/reserva-publica.component';
import { ReservaDetalleComponent } from './reservas/reserva-detalle.component';
import { ReservaListaComponent } from './reservas/reserva-lista.component';
import { ReservaNuevaComponent } from './reservas/reserva-nueva.component';
import { SaludComponent } from './salud/salud.component';
import { TableroComponent } from './tablero/tablero.component';

export const routes: Routes = [
  { path: '', component: TableroComponent, title: 'Tablero' },
  { path: 'disponibilidad', component: DisponibilidadComponent, title: 'Disponibilidad' },
  { path: 'login', component: LoginComponent, title: 'Iniciar sesión' },
  { path: 'reservar', component: ReservaPublicaComponent, title: 'Reservar en línea' },
  { path: 'pre-registro', component: PreRegistroPublicoComponent, title: 'Pre-registro' },
  {
    path: 'pre-registros',
    component: PreRegistroListaComponent,
    canActivate: [permisoGuard('ESTANCIA_LEER')],
    title: 'Pre-registros',
  },
  {
    path: 'reservas',
    component: ReservaListaComponent,
    canActivate: [autenticadoGuard],
    title: 'Reservas',
  },
  {
    path: 'reservas/nueva',
    component: ReservaNuevaComponent,
    canActivate: [autenticadoGuard],
    title: 'Nueva reserva',
  },
  {
    path: 'reservas/:id',
    component: ReservaDetalleComponent,
    canActivate: [autenticadoGuard],
    title: 'Ficha de reserva',
  },
  {
    path: 'estancias',
    loadComponent: () =>
      import('./estancias/estancia-lista.component').then((modulo) => modulo.EstanciaListaComponent),
    canActivate: [autenticadoGuard],
    title: 'Estancias',
  },
  {
    path: 'estancias/:id',
    loadComponent: () =>
      import('./estancias/estancia-detalle.component').then((modulo) => modulo.EstanciaDetalleComponent),
    canActivate: [autenticadoGuard],
    title: 'Detalle de estancia',
  },
  {
    path: 'limpieza',
    loadComponent: () =>
      import('./limpieza/limpieza.component').then((modulo) => modulo.LimpiezaComponent),
    canActivate: [autenticadoGuard],
    title: 'Limpieza',
  },
  {
    path: 'calendario',
    loadComponent: () =>
      import('./calendario/calendario.component').then((modulo) => modulo.CalendarioComponent),
    canActivate: [autenticadoGuard],
    title: 'Calendario de habitaciones',
  },
  {
    path: 'tarifas',
    loadComponent: () =>
      import('./tarifas/tarifas.component').then((modulo) => modulo.TarifasComponent),
    canActivate: [autenticadoGuard],
    title: 'Tarifas',
  },
  {
    path: 'reportes',
    component: ReportesComponent,
    canActivate: [permisoGuard('REPORTE_VER')],
    title: 'Reportes',
  },
  {
    path: 'bitacora',
    component: BitacoraComponent,
    canActivate: [permisoGuard('REPORTE_VER')],
    title: 'Bitácora',
  },
  {
    path: 'roles',
    component: RolesComponent,
    canActivate: [permisoGuard('USUARIO_ADMINISTRAR')],
    title: 'Roles y usuarios',
  },
  { path: 'salud', component: SaludComponent, title: 'Salud del sistema' },
  { path: '**', redirectTo: '' },
];
