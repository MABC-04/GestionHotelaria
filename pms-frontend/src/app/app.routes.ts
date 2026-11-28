import { Routes } from '@angular/router';

import { autenticadoGuard } from './auth.guard';
import { DisponibilidadComponent } from './disponibilidad/disponibilidad.component';
import { LoginComponent } from './login/login.component';
import { ReservaDetalleComponent } from './reservas/reserva-detalle.component';
import { ReservaListaComponent } from './reservas/reserva-lista.component';
import { ReservaNuevaComponent } from './reservas/reserva-nueva.component';
import { SaludComponent } from './salud/salud.component';
import { TableroComponent } from './tablero/tablero.component';

export const routes: Routes = [
  { path: '', component: TableroComponent, title: 'Tablero' },
  { path: 'disponibilidad', component: DisponibilidadComponent, title: 'Disponibilidad' },
  { path: 'login', component: LoginComponent, title: 'Iniciar sesión' },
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
  { path: 'salud', component: SaludComponent, title: 'Salud del sistema' },
  { path: '**', redirectTo: '' },
];
