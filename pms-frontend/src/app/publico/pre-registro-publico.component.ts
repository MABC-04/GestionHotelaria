import { HttpErrorResponse } from '@angular/common/http';
import { Component, OnInit, inject, signal } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { RouterLink } from '@angular/router';

import { mensajeErrorApi } from '../error-api';
import { AvisoComponent, EncabezadoPaginaComponent, EstadoVacioComponent } from '../ui/ui';
import { PreRegistroPublico, PublicoService } from './publico.service';

type EstadoVista = 'cargando' | 'formulario' | 'completado' | 'invalido';

/** Versión de términos vigente en la interfaz; el servidor conserva la aceptada. */
const VERSION_TERMINOS = 'v1';

@Component({
  selector: 'app-pre-registro-publico',
  imports: [ReactiveFormsModule, RouterLink, EncabezadoPaginaComponent, AvisoComponent, EstadoVacioComponent],
  template: `
    <app-encabezado-pagina
      etiqueta="Pre-registro"
      titulo="Adelanta los datos de tu llegada"
      subtitulo="Este enlace es personal y de un solo uso."
    />

    @if (error(); as mensaje) {
      <app-aviso tipo="error"><span aria-live="assertive">{{ mensaje }}</span></app-aviso>
    }

    @switch (vista()) {
      @case ('cargando') {
        <app-estado-vacio mensaje="Validando el enlace de pre-registro…" />
      }
      @case ('invalido') {
        <section class="panel">
          <h2>Enlace no disponible</h2>
          <p>El enlace de pre-registro es inválido, venció o fue revocado. Solicita uno nuevo al hotel.</p>
          <a class="boton boton--suave" routerLink="/reservar">Volver a la reserva</a>
        </section>
      }
      @case ('completado') {
        <section class="panel">
          <p class="etiqueta">Confirmado</p>
          <h2>Pre-registro completado</h2>
          @if (preRegistro(); as registro) {
            <p>Llegada estimada: <strong>{{ registro.llegadaEstimada ?? 'Sin indicar' }}</strong></p>
            <p>Versión de términos aceptada: {{ registro.versionTerminos }}</p>
          }
          <p>Presenta tu identificación al llegar. La recepción validará los datos.</p>
        </section>
      }
      @case ('formulario') {
        <section class="panel">
          @if (preRegistro(); as registro) {
            <p class="etiqueta">Estado: {{ registro.estado }}</p>
          }
          <form class="formulario" [formGroup]="formulario" (ngSubmit)="completar()" novalidate>
            <label class="campo">
              <span>Hora estimada de llegada (opcional)</span>
              <input type="time" formControlName="llegadaEstimada" />
            </label>
            <label class="campo">
              <span>Versión de términos</span>
              <input formControlName="versionTerminos" readonly />
            </label>
            <label class="consentimiento">
              <input type="checkbox" formControlName="aceptaCondiciones" />
              <span>Acepto los términos y condiciones del pre-registro.</span>
            </label>
            @if (mostrarError()) {
              <small class="error-campo">Acepta las condiciones para completar el pre-registro.</small>
            }
            <button class="boton" type="submit" [disabled]="enviando()">
              {{ enviando() ? 'Guardando…' : 'Completar pre-registro' }}
            </button>
          </form>
        </section>
      }
    }
  `,
  styles: `
    .panel { display: grid; gap: 12px; }
    .panel h2 { margin: 0; font-family: var(--serif); }
    .formulario { display: grid; gap: 14px; max-width: 520px; }
    .consentimiento { display: flex; align-items: start; gap: 10px; color: var(--tenue); font-size: 0.86rem; }
    .consentimiento input { margin-top: 3px; }
    .error-campo { color: var(--rojo); font-size: 0.8rem; }
    .etiqueta { color: var(--tenue); font-size: 0.8rem; }
  `,
})
export class PreRegistroPublicoComponent implements OnInit {
  private readonly servicio = inject(PublicoService);
  private readonly fb = inject(FormBuilder);

  readonly vista = signal<EstadoVista>('cargando');
  readonly preRegistro = signal<PreRegistroPublico | null>(null);
  readonly error = signal<string | null>(null);
  readonly enviando = signal(false);

  readonly formulario = this.fb.nonNullable.group({
    llegadaEstimada: [''],
    versionTerminos: [VERSION_TERMINOS, Validators.required],
    aceptaCondiciones: [false, Validators.requiredTrue],
  });

  private token = '';
  private clave = '';

  ngOnInit(): void {
    this.token = this.leerTokenDelFragmento();
    if (!this.token || !/^[A-Za-z0-9_-]{20,}$/.test(this.token)) {
      this.vista.set('invalido');
      return;
    }
    this.consultar();
  }

  completar(): void {
    if (this.formulario.invalid) {
      this.formulario.markAllAsTouched();
      this.error.set('Acepta las condiciones para completar el pre-registro.');
      return;
    }
    if (this.enviando()) return;
    this.enviando.set(true);
    this.error.set(null);
    this.clave ||= crypto.randomUUID();
    const valor = this.formulario.getRawValue();
    this.servicio.completarPreRegistro(this.token, this.clave, {
      llegadaEstimada: valor.llegadaEstimada || null,
      aceptaCondiciones: valor.aceptaCondiciones,
      versionTerminos: valor.versionTerminos.trim(),
    }).subscribe({
      next: (registro) => {
        this.enviando.set(false);
        this.preRegistro.set(registro);
        this.vista.set('completado');
      },
      error: (fallo: unknown) => {
        this.enviando.set(false);
        if (fallo instanceof HttpErrorResponse && fallo.status === 401) {
          this.error.set('El enlace venció o fue revocado. Solicita uno nuevo al hotel.');
          this.vista.set('invalido');
          return;
        }
        this.error.set(mensajeErrorApi(fallo, 'No se pudo completar el pre-registro.'));
      },
    });
  }

  mostrarError(): boolean {
    const control = this.formulario.controls.aceptaCondiciones;
    return control.invalid && (control.touched || control.dirty);
  }

  private consultar(): void {
    this.servicio.consultarPreRegistro(this.token).subscribe({
      next: (registro) => {
        this.preRegistro.set(registro);
        this.formulario.patchValue({
          llegadaEstimada: registro.llegadaEstimada ?? '',
          versionTerminos: registro.versionTerminos ?? VERSION_TERMINOS,
          aceptaCondiciones: registro.aceptaCondiciones,
        });
        this.vista.set(registro.estado === 'COMPLETADO' ? 'completado' : 'formulario');
      },
      error: (fallo: unknown) => {
        if (fallo instanceof HttpErrorResponse && fallo.status === 401) {
          this.vista.set('invalido');
          return;
        }
        this.error.set(mensajeErrorApi(fallo, 'No se pudo consultar el pre-registro.'));
        this.vista.set('invalido');
      },
    });
  }

  /** El token viaja en el fragmento y se retira de la barra antes de usarlo. */
  private leerTokenDelFragmento(): string {
    const token = window.location.hash.startsWith('#') ? window.location.hash.slice(1) : '';
    if (token) {
      window.history.replaceState(null, '', `${window.location.pathname}${window.location.search}`);
    }
    return token;
  }
}
