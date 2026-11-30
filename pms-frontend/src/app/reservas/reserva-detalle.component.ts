import { Component, OnInit, inject, signal } from '@angular/core';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';

import { AuthService } from '../auth.service';
import { BitacoraEntry, BitacoraService } from '../bitacora.service';
import { mensajeErrorApi } from '../error-api';
import { HuespedService, Perfil } from '../huesped.service';
import { ReservaDetalle, ReservaService, ResultadoNoShow } from '../reserva.service';
import { AvisoComponent, EncabezadoPaginaComponent, EstadoVacioComponent, TarjetaDatoComponent } from '../ui/ui';

@Component({
  selector: 'app-reserva-detalle',
  imports: [RouterLink, EncabezadoPaginaComponent, TarjetaDatoComponent, AvisoComponent, EstadoVacioComponent],
  templateUrl: './reserva-detalle.component.html',
  styleUrl: './reserva-detalle.component.css',
})
export class ReservaDetalleComponent implements OnInit {
  private readonly ruta = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private readonly servicio = inject(ReservaService);
  private readonly huesped = inject(HuespedService);
  private readonly bitacoraServicio = inject(BitacoraService);
  readonly auth = inject(AuthService);

  readonly id = this.ruta.snapshot.paramMap.get('id') ?? '';
  readonly reserva = signal<ReservaDetalle | null>(null);
  readonly cargando = signal(true);
  readonly error = signal<string | null>(null);
  readonly cancelada = signal(false);
  readonly cargo = signal<number | null>(null);
  readonly enviando = signal(false);
  readonly exito = signal<string | null>(null);
  readonly motivoLlegadaAnticipada = signal('');
  readonly motivoEstadoHabitacion = signal('');
  readonly perfil = signal<Perfil | null>(null);
  readonly cargandoPerfil = signal(false);
  readonly errorPerfil = signal<string | null>(null);
  readonly guardandoPerfil = signal(false);
  readonly notasPerfil = signal('');
  readonly preferenciasPerfil = signal('');
  readonly entradasBitacora = signal<BitacoraEntry[]>([]);
  readonly resultadoNoShow = signal<ResultadoNoShow | null>(null);

  ngOnInit(): void {
    this.cargar();
    this.cargarComplementos();
  }

  /** Perfil del titular y auditoría de la reserva (S4), sin recargar la ficha. */
  cargarComplementos(): void {
    if (this.auth.tienePermiso('ESTANCIA_LEER')) {
      this.cargandoPerfil.set(true);
      this.huesped.perfil(this.id).subscribe({
        next: (respuesta) => {
          this.perfil.set(respuesta);
          this.notasPerfil.set(respuesta?.notas ?? '');
          this.preferenciasPerfil.set(respuesta?.preferencias ?? '');
          this.cargandoPerfil.set(false);
        },
        error: (error) => {
          this.perfil.set(null);
          this.errorPerfil.set(mensajeErrorApi(error, 'No se pudo cargar el perfil del huésped.'));
          this.cargandoPerfil.set(false);
        },
      });
    }
    if (this.auth.tienePermiso('REPORTE_VER')) {
      this.bitacoraServicio.listar({ entidad: 'reserva', entidadId: this.id, pagina: 0, tamano: 50 }).subscribe({
        next: (respuesta) => this.entradasBitacora.set(respuesta.contenido),
        error: () => this.entradasBitacora.set([]),
      });
    }
  }

  actualizarPerfil(): void {
    if (this.guardandoPerfil()) return;
    this.guardandoPerfil.set(true);
    this.errorPerfil.set(null);
    this.exito.set(null);
    this.huesped.actualizarPerfil(this.id, {
      notas: this.opcional(this.notasPerfil()),
      preferencias: this.opcional(this.preferenciasPerfil()),
    }).subscribe({
      next: (respuesta) => {
        this.perfil.set(respuesta);
        this.notasPerfil.set(respuesta.notas ?? '');
        this.preferenciasPerfil.set(respuesta.preferencias ?? '');
        this.guardandoPerfil.set(false);
        this.exito.set('Notas y preferencias actualizadas.');
      },
      error: (error) => {
        this.errorPerfil.set(mensajeErrorApi(error, 'No se pudieron actualizar las notas y preferencias.'));
        this.guardandoPerfil.set(false);
      },
    });
  }

  cambiarPerfil(campo: 'notas' | 'preferencias', evento: Event): void {
    const valor = (evento.target as HTMLTextAreaElement).value;
    (campo === 'notas' ? this.notasPerfil : this.preferenciasPerfil).set(valor);
  }

  cargar(): void {
    this.cargando.set(true);
    this.servicio.obtener(this.id).subscribe({
      next: (respuesta) => {
        this.reserva.set(respuesta);
        this.cargando.set(false);
      },
      error: (error) => {
        this.error.set(mensajeErrorApi(error, 'No se pudo cargar la ficha de la reserva.'));
        this.cargando.set(false);
      },
    });
  }

  cargoTexto(): string {
    return (this.cargo() ?? 0).toFixed(2);
  }

  cancelar(): void {
    if (this.enviando()) return;
    const motivo = window.prompt('Motivo de la cancelación', 'Cambio de planes');
    if (motivo === null) return;
    this.enviando.set(true);
    this.servicio.cancelar(this.id, motivo).subscribe({
      next: (respuesta) => {
        this.cancelada.set(true);
        this.cargo.set(respuesta.cargo);
        this.enviando.set(false);
        this.cargar();
      },
      error: (error) => {
        this.error.set(mensajeErrorApi(error, 'No se pudo cancelar la reserva.'));
        this.enviando.set(false);
      },
    });
  }

  confirmar(): void {
    if (this.enviando()) return;
    this.iniciarEnvio();
    this.servicio.confirmar(this.id).subscribe({
      next: () => {
        this.enviando.set(false);
        this.exito.set('Reserva confirmada.');
        this.cargar();
      },
      error: (error) => {
        this.error.set(mensajeErrorApi(error, 'No se pudo confirmar la reserva.'));
        this.enviando.set(false);
      },
    });
  }

  checkIn(): void {
    if (this.enviando()) return;
    this.iniciarEnvio();
    this.servicio.checkIn(this.id, {
      motivoLlegadaAnticipada: this.opcional(this.motivoLlegadaAnticipada()),
      motivoEstadoHabitacion: this.opcional(this.motivoEstadoHabitacion()),
    }).subscribe({
      next: (estancia) => {
        this.enviando.set(false);
        this.cargar();
        void this.router.navigate(['/estancias', estancia.id], { queryParams: { creada: 'check-in' } });
      },
      error: (error) => {
        this.error.set(mensajeErrorApi(error, 'No se pudo registrar el check-in.'));
        this.enviando.set(false);
      },
    });
  }

  registrarNoShow(): void {
    if (this.enviando()) return;
    const confirmado = window.confirm(
      'Registrar no-show manual. Se aplicará el cargo de la política de cancelación y la habitación quedará libre.',
    );
    if (!confirmado) return;
    this.iniciarEnvio();
    this.servicio.registrarNoShow(this.id, crypto.randomUUID()).subscribe({
      next: (resultado) => {
        this.resultadoNoShow.set(resultado);
        this.enviando.set(false);
        this.exito.set('No-show registrado.');
        this.cargar();
      },
      error: (error) => {
        this.error.set(mensajeErrorApi(error, 'No se pudo registrar el no-show.'));
        this.enviando.set(false);
      },
    });
  }

  actualizarMotivo(tipo: 'llegada' | 'habitacion', evento: Event): void {
    const valor = (evento.target as HTMLTextAreaElement).value;
    (tipo === 'llegada' ? this.motivoLlegadaAnticipada : this.motivoEstadoHabitacion).set(valor);
  }

  /** Fechas ISO legibles y deterministas (sin depender de la configuración regional). */
  formatearFecha(iso: string | null): string {
    if (!iso) return '—';
    const partes = /^(\d{4})-(\d{2})-(\d{2})T(\d{2}):(\d{2})/.exec(iso);
    return partes ? `${partes[3]}/${partes[2]}/${partes[1]} ${partes[4]}:${partes[5]}` : iso;
  }

  valorBitacora(valor: string | null): string {
    return valor ?? '—';
  }

  /** Estados agregados por el servidor; el backend los omite sin permiso. */
  textoIntegracion(valor: string | null | undefined): string {
    if (!valor) return '—';
    const etiquetas: Record<string, string> = {
      SIN_PAGO: 'Sin pago registrado',
      PENDIENTE: 'Pendiente',
      APROBADO: 'Aprobado',
      RECHAZADO: 'Rechazado',
      CANCELADO: 'Cancelado',
      REEMBOLSADO: 'Reembolsado',
      SIN_PRE_REGISTRO: 'No iniciado',
      BORRADOR: 'Borrador',
      COMPLETADO: 'Completado',
      VENCIDO: 'Vencido',
      SIN_NOTIFICACIONES: 'Sin envíos',
      ENVIADA: 'Enviada',
      FALLIDA: 'Fallida',
      CANCELADA: 'Cancelada',
    };
    return etiquetas[valor] ?? valor;
  }

  private iniciarEnvio(): void {
    this.enviando.set(true);
    this.error.set(null);
    this.exito.set(null);
  }

  private opcional(valor: string): string | null {
    return valor.trim() || null;
  }
}
