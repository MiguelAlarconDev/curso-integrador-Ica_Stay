import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { HotelCover } from './hotel-cover';

describe('HotelCover image errors', () => {
  it('uses the labelled fallback when the content fails, without looping', () => {
    TestBed.configureTestingModule({ imports: [HotelCover], providers: [provideHttpClient(), provideHttpClientTesting()] });
    const fixture = TestBed.createComponent(HotelCover);
    fixture.componentRef.setInput('hotelId', 'h'); fixture.componentRef.setInput('name', 'Hotel');
    fixture.componentRef.setInput('fallback', { src: '/images/home/hotel-dunas.webp', alt: 'Referencial' });
    fixture.detectChanges();
    const http = TestBed.inject(HttpTestingController);
    http.expectOne('http://localhost:8080/api/v1/hotels/h/photos').flush([
      { id: 'p', url: '/api/v1/hotels/h/photos/p/content', isCover: true },
    ]);
    fixture.detectChanges();
    const page: HTMLElement = fixture.nativeElement;
    page.querySelector('img')!.dispatchEvent(new Event('error')); fixture.detectChanges();
    expect(page.querySelector('img')!.getAttribute('src')).toBe('/images/home/hotel-dunas.webp');
    expect(page.textContent).toContain('Imagen referencial');
    page.querySelector('img')!.dispatchEvent(new Event('error')); fixture.detectChanges();
    http.verify();
  });
});
