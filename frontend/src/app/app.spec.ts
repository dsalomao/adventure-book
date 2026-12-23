import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { App } from './app';

describe('App', () => {
  let fixture: ComponentFixture<App>;
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      imports: [App],
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
    });
    fixture = TestBed.createComponent(App);
    http = TestBed.inject(HttpTestingController);
    fixture.detectChanges();
  });

  function status(): string {
    return fixture.nativeElement.querySelector('[role=status]').textContent;
  }

  it('says that it is connecting until the server answers', () => {
    expect(status()).toContain('Connecting');
  });

  it('says that the server is ready', async () => {
    http.expectOne('/api/health').flush({ status: 'UP' });
    await fixture.whenStable();

    expect(status()).toContain('is ready');
  });

  it('says so when the server cannot reach Kafka', async () => {
    http
      .expectOne('/api/health')
      .flush({ status: 'DOWN' }, { status: 503, statusText: 'Service Unavailable' });
    await fixture.whenStable();

    expect(status()).toContain('not available');
  });
});
