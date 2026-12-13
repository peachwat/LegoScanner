# LegoScanner

Aplikacja mobilna do wspomagania kompletowania zestawów LEGO z wykorzystaniem analizy obrazu.
Projekt powstał jako część pracy inżynierskiej na kierunku Informatyka, Wydział Elektroniki,
Telekomunikacji i Informatyki Politechniki Gdańskiej.

## Opis

Aplikacja pobiera inwentarz wybranego zestawu z otwartej bazy Rebrickable, a następnie
na podstawie zdjęć wykonanych przez użytkownika rozpoznaje leżące na nich klocki
i oznacza elementy zestawu jako dostępne. Rozpoznawanie ograniczono do elementów
występujących w jednym, zdefiniowanym zestawie, co upraszcza problem klasyfikacji.

Wynik nie jest przyjmowany bezwarunkowo. Każde wykrycie ma poziom pewności, a te mniej
pewne trafiają do ręcznej weryfikacji. Użytkownik może potwierdzić wynik, zmienić
rozpoznany element lub kolor, usunąć błędne wykrycie albo zaznaczyć ręcznie klocek,
którego model nie zauważył.

## Funkcje

- pobranie inwentarza zestawu z Rebrickable wraz ze zdjęciami, nazwami, kolorami i licznikiem
  kompletności; przy przekroczeniu limitu zapytań używana jest lista zapisana w pamięci telefonu
- zdjęcie z aparatu (CameraX) albo wczytane z pamięci urządzenia, z poprawną orientacją
- wybór modelu rozpoznawania: chmurowy RF-DETR Small z Roboflow albo lokalny YOLO26s,
  działający na telefonie bez internetu
- usuwanie podwójnych ramek wokół tego samego klocka
- dopasowanie koloru do palety Rebrickable
- automatyczne zaliczanie pewnych wyników i weryfikacja niepewnych, z powiększaniem zdjęcia
- ręczne dodawanie klocków pominiętych przez model
- podgląd klocków odrzuconych automatycznie, z powodem odrzucenia i możliwością
  przywrócenia błędnie odrzuconych
- przycisk zakończenia sprawdzania zdjęcia z podaniem liczby klocków, które na nim leżą
- historia analiz i eksport danych pomiarowych do pliku CSV
- motyw jasny, ciemny lub zgodny z telefonem oraz cztery palety kolorów

## Wymagania

- Android Studio w wersji Ladybug lub nowszej
- JDK w wersji 21, ponieważ Gradle 8.13 nie obsługuje wersji nowszych niż 23
- Android SDK 36
- urządzenie z systemem Android 7.0 (API 24) lub nowszym albo emulator

## Konfiguracja środowiska

### Pobranie repozytorium

```bash
git clone https://github.com/peachwat/LegoScanner.git
cd LegoScanner
```

### Utworzenie pliku konfiguracyjnego

Plik `local.properties` nie jest przechowywany w repozytorium, ponieważ zawiera ścieżki
zależne od stanowiska pracy oraz klucze dostępu do zewnętrznych usług. W repozytorium
znajduje się jedynie wzorzec `local.properties.example`, który należy skopiować i zmienić
nazwę kopii na `local.properties`.

Wymagane wartości:

```properties
sdk.dir=C\:\\Users\\NAZWA_UZYTKOWNIKA\\AppData\\Local\\Android\\Sdk

REBRICKABLE_API_KEY=
ROBOFLOW_API_KEY=
ROBOFLOW_MODEL_ID=-f5nom/lego-scanner-5-rfdetr-small-t1
```

**`sdk.dir`** - ścieżka do Android SDK. Można ją odczytać w oknie
File → Settings → Languages & Frameworks → Android SDK. Format wymaga podwójnych
ukośników odwrotnych oraz znaku `\:` po literze dysku.

**`REBRICKABLE_API_KEY`** - klucz dostępu do API Rebrickable, generowany po założeniu
bezpłatnego konta pod adresem https://rebrickable.com/api/. Jest wymagany zawsze.

**`ROBOFLOW_API_KEY`** - klucz dostępu do usługi Roboflow, dostępny pod adresem
https://app.roboflow.com/settings/api. Jest potrzebny tylko dla modelu chmurowego.

**`ROBOFLOW_MODEL_ID`** - identyfikator modelu detekcji w usłudze Roboflow. Aplikacja
wstawia go bez zmian do adresu `https://serverless.roboflow.com/ROBOFLOW_MODEL_ID`.
Model wytrenowany na naszym zbiorze danych ma identyfikator
`-f5nom/lego-scanner-5-rfdetr-small-t1` i jest to wartość wskazana w przykładzie powyżej.
Jest potrzebny tylko dla modelu chmurowego. Klucz `ROBOFLOW_API_KEY` musi należeć do
konta, które ma dostęp do tego modelu.

Model lokalny działa bez kluczy Roboflow, więc tryb offline można uruchomić,
zostawiając dwie ostatnie wartości puste. Rebrickable jest potrzebne nadal, aby pobrać
inwentarz zestawu.

### Konfiguracja JDK

W oknie File → Settings → Build, Execution, Deployment → Build Tools → Gradle
należy ustawić parametr **Gradle JDK** na wersję 21. Gradle 8.13 obsługuje wersje
od 8 do 23, a przy nowszej synchronizacja kończy się błędem niezgodności.

### Model lokalny

Model offline znajduje się w katalogu `app/src/main/assets`:

- `lego_model.tflite` - model YOLO26s wyeksportowany do formatu LiteRT, około 38 MB
- `labels.txt` - nazwy klas w kolejności zgodnej z modelem, po jednej w linii

Aby podmienić model, należy zastąpić oba pliki. Liczba linii w `labels.txt` musi być równa
liczbie klas modelu, w przeciwnym razie aplikacja zgłosi błąd. Obsługiwane jest wyjście
end-to-end YOLO26 oraz klasyczne wyjście YOLO z dodatkowym NMS.

### Uruchomienie

Po uzupełnieniu konfiguracji należy wykonać synchronizację projektu
(File → Sync Project with Gradle Files), a następnie uruchomić aplikację.

## Użycie

1. Na ekranie głównym wpisz numer zestawu razem z sufiksem wersji, na przykład `30510-1`.
   Aplikacja pobierze listę elementów.
2. W zakładce aparatu wybierz model, chmurowy albo offline, a następnie zrób zdjęcie
   lub wczytaj je z pamięci telefonu.
3. Sprawdź wyniki. Pewne wykrycia są zaliczone automatycznie, a niepewne czekają na decyzję.
   Poprawne potwierdź, błędne zmień lub usuń, a pominięte klocki zaznacz ręcznie.
4. Przejrzyj odrzucone wykrycia. Jeśli któreś było odrzucone niesłusznie, wskaż, jaki klocek
   tam leży.
5. Kliknij **Zakończ sprawdzanie** i podaj, ile klocków leży na zdjęciu.
6. W zakładce historii możesz wyeksportować wyniki do pliku CSV i udostępnić go.

## Najczęstsze problemy

| Objaw                                | Przyczyna |
|--------------------------------------|---|
| `SDK location not found`             | Brak pliku `local.properties` lub nieprawidłowa wartość `sdk.dir` |
| `Gradle JVM version is incompatible` | Wersja JDK spoza zakresu obsługiwanego przez Gradle 8.13 |
| `index.lock: File exists`            | Przerwana operacja Git, wymagane usunięcie pliku `.git/index.lock` |
| Komunikat „Błędny klucz API"         | Brak wartości `REBRICKABLE_API_KEY` lub pominięta synchronizacja projektu |
| Komunikat „Nie znaleziono zestawu"   | Numer zestawu podany bez sufiksu wersji, na przykład `30510` zamiast `30510-1` |
| Model chmurowy zgłasza brak konfiguracji | Puste `ROBOFLOW_API_KEY` lub `ROBOFLOW_MODEL_ID`; użyj modelu offline albo uzupełnij klucze |
| Błąd modelu offline                  | Liczba klas w `labels.txt` różni się od liczby klas modelu |

## Architektura

W projekcie zastosowano podział warstwowy, oddzielający dostęp do danych od logiki
prezentacji. Stan ekranu opisany jest typem zamkniętym, co pozwala obsłużyć ładowanie,
powodzenie i błąd w sposób kompletny i sprawdzany na etapie kompilacji. Oba modele
rozpoznawania implementują wspólny interfejs `Detector`, więc reszta aplikacji nie zależy
od tego, który z nich został wybrany.

```
app/src/main/java/com/example/legoscanner/
├── Config.kt                  parametry i progi, klucze z BuildConfig
├── MainActivity.kt            nawigacja dolna, obsługa obszarów systemowych
├── HomeFragment.kt            lista elementów zestawu, wybór motywu
├── CameraFragment.kt          akwizycja obrazu, wyniki, weryfikacja i odrzucenia
├── HistoryFragment.kt         historia skanowań i eksport danych
├── PartsAdapter.kt            adapter listy elementów
├── data/
│   ├── RebrickableModels.kt   model danych inwentarza
│   ├── RebrickableApi.kt      punkty końcowe Rebrickable
│   ├── PartsRepository.kt     pobieranie inwentarza, pamięć podręczna, obsługa błędów
│   ├── Detector.kt            interfejs modelu i wybór modelu
│   ├── RoboflowDetector.kt    model chmurowy
│   ├── OnDeviceDetector.kt    model lokalny LiteRT
│   ├── RoboflowApi.kt         punkt końcowy usługi detekcji
│   ├── RoboflowModels.kt      model danych detekcji i odrzuceń
│   ├── ApiClient.kt           konfiguracja klientów HTTP
│   ├── DetectionRepository.kt filtr duplikatów i zestawu, dopasowanie koloru
│   ├── ClassMapping.kt        odwzorowanie klas modelu na numery katalogowe
│   ├── ModelStore.kt          zapamiętany wybór modelu
│   ├── ThemeStore.kt          zapamiętany motyw i paleta
│   ├── SetStore.kt            wybrany zestaw
│   ├── ProgressStore.kt       liczniki skompletowanych elementów
│   ├── ScanRecord.kt          rekord analizy, wykryć i odrzuceń
│   ├── HistoryStore.kt        trwała historia skanowań
│   └── CsvExporter.kt         eksport wyników do pliku CSV
├── ui/
│   ├── HomeViewModel.kt       stan ekranu listy
│   ├── CameraViewModel.kt     stan skanowania, weryfikacji i odrzuceń
│   ├── HistoryViewModel.kt    historia i statystyki zbiorcze
│   ├── DetectionOverlayView.kt rysowanie ramek na zdjęciu
│   ├── ManualBoxView.kt       ręczne zaznaczanie pominiętego klocka
│   ├── ZoomableFrameLayout.kt powiększanie zdjęcia
│   ├── PartPickerSheet.kt     wybór elementu z zestawu
│   ├── DetectionsAdapter.kt   lista rozpoznanych elementów
│   ├── RejectedAdapter.kt     lista odrzuconych wykryć
│   └── HistoryAdapter.kt      lista skanowań
└── util/
    ├── ImageUtils.kt          skalowanie, orientacja zdjęcia, kodowanie base64
    ├── ColorMatcher.kt        wyznaczanie koloru elementu z pikseli
    └── DuplicateFilter.kt     usuwanie podwójnych ramek
```

### Rozpoznawanie elementu

Identyfikacja elementu przebiega dwuetapowo, ponieważ model detekcji rozpoznaje
wyłącznie kształt, natomiast inwentarz Rebrickable opisuje pozycję jako parę
element-kolor.

**Kształt** wyznacza wybrany model. RF-DETR Small działa w chmurze Roboflow, a YOLO26s
uruchamiany jest lokalnie na telefonie. Każdy zwraca klasę i poziom pewności dla wykrytego
obiektu.

**Duplikaty** usuwa `DuplicateFilter`. Modele czasem zaznaczają jeden klocek kilka razy,
często z różnymi klasami, których zwykłe NMS liczone osobno dla każdej klasy nie usuwa.
Zostaje ramka o najwyższej pewności, a pozostałe, które nakładają się na nią w dużym
stopniu albo leżą prawie całe w jej wnętrzu, są odrzucane. Odrzucone ramki zapisuje się
z powodem, żeby można je było sprawdzić.

**Zestaw** ogranicza wynik do klas występujących w inwentarzu. Detekcje klas spoza zestawu
są odrzucane jako element spoza zestawu.

**Kolor** wyznaczany jest lokalnie w module `ColorMatcher`. Z centralnej części ramki
pobierana jest siatka pikseli, dla której liczona jest mediana każdej składowej RGB.
Mediana zamiast średniej ogranicza wpływ refleksów świetlnych i cieni między elementami.
Uzyskana barwa porównywana jest z kolorami, w których dany element występuje w zestawie,
przy użyciu metryki *redmean*, uwzględniającej nierównomierną wrażliwość oka na poszczególne
składowe. Barwa jest sprawdzana także dla elementu występującego w zestawie w jednym kolorze.
Nie ma wtedy drugiej barwy do porównania, więc o niepewności decyduje wyłącznie odległość
od barwy wzorcowej.

Wynik koloru jest niepewny, gdy dwa najbliższe kolory różnią się mniej niż przyjęty
margines albo gdy najlepsze dopasowanie leży zbyt daleko od zmierzonej barwy. Takie
przypadki kierowane są do ręcznej weryfikacji.

**Orientacja zdjęcia.** Od Androida 9 obraz dekodowany jest przez `ImageDecoder`, który
stosuje orientację zapisaną w pliku. Na starszych wersjach obrót według EXIF wykonywany
jest ręcznie. Dzięki temu zdjęcia z aparatu i z galerii mają ten sam układ ramek.

### Progi decyzyjne

| Parametr | Wartość | Znaczenie |
|---|---|---|
| `CONFIDENCE_ACCEPT` | 0,75 | od tej wartości i dla pewnego koloru element jest zaliczany automatycznie |
| `CONFIDENCE_REVIEW` | 0,40 | wartość graniczna dla wyników kierowanych do weryfikacji |
| `MIN_CONFIDENCE` | 0,30 | poniżej detekcja jest odrzucana jako zbyt słaba |
| `AMBIGUITY_MARGIN` | 60 | minimalna różnica między dwoma najbliższymi kolorami |
| `MAX_TRUSTED_DISTANCE` | 110 | maksymalna akceptowalna odległość barwy |

Model lokalny przekazuje dalej detekcje od pewności 0,25, a model chmurowy stosuje próg
usługi Roboflow, równy 0,40 w opisanych pomiarach.
Dalsze decyzje podejmuje wspólna logika aplikacji z powyższymi progami.

### Weryfikacja i odrzucenia

Wykrycia mają status: zaliczone automatycznie, do weryfikacji, potwierdzone, poprawione,
usunięte albo dodane ręcznie. Klocek dodany ręcznie oznacza element pominięty przez model.

Wykrycia odrzucone automatycznie, czyli duplikaty, elementy spoza zestawu i detekcje
poniżej progu, są dostępne w osobnym widoku. Dla każdego z nich użytkownik może wskazać,
że odrzucenie było błędne, i podać klocek, który tam leży. Taki wpis zostaje przywrócony
do listy wyników.

Przycisk **Zakończ sprawdzanie** zamyka analizę zdjęcia. Użytkownik potwierdza, że
przejrzał wszystkie wykrycia i odrzucenia, i podaje liczbę klocków leżących na zdjęciu.
Ta liczba pozwala później wyznaczyć czułość rozwiązania, czyli odsetek klocków znalezionych
przez system.

### Zbieranie danych pomiarowych

Każda analiza zapisywana jest w historii razem z modelem, czasem rozpoznania, nazwą zdjęcia,
rozmiarem obrazu, informacją o pochodzeniu listy elementów i o zakończeniu sprawdzania.
Zapisywane są także wszystkie wykrycia ze statusem końcowym, wartościami początkowymi
i końcowymi elementu oraz koloru, pewnością, niepewnością koloru i położeniem ramki.
Zapisywane są również wszystkie odrzucenia automatyczne z powodem i oceną użytkownika.

Historię można wyeksportować do pliku CSV z separatorem `;`. Typ wiersza opisuje kolumna
`row_type`:

| Wartość | Znaczenie |
|---|---|
| `DETECTION` | wykrycie lub klocek dodany ręcznie |
| `REJECTED` | wykrycie odrzucone automatycznie |
| `EMPTY_ANALYSIS` | analiza bez żadnych wykryć |

Kolumny opisujące analizę powtarzają się w każdym wierszu, więc plik można grupować po numerze
analizy bez łączenia tabel. Numer wykrycia `item_id` jest unikalny tylko w obrębie analizy,
dlatego jednoznaczny klucz wiersza to para `analysis_no` i `item_id`. Plik ma znacznik BOM,
żeby Excel poprawnie odczytał polskie znaki.

## Wykorzystane technologie

Kotlin, Android SDK 36, CameraX, Retrofit, Gson, OkHttp, Coil, RecyclerView, ViewModel,
Kotlin Coroutines i StateFlow, Navigation Component, LiteRT.

## Ograniczenia

- Model chmurowy wymaga połączenia z internetem, a lista elementów zestawu pobierana jest
  z Rebrickable, więc pierwsze użycie zestawu także go wymaga.
- Wyznaczanie koloru opiera się na barwie z wnętrza ramki i jest wrażliwe na oświetlenie
  oraz na tło widoczne w ramce. Elementy przezroczyste rozpoznawane są najsłabiej.
- Aplikacja nie zastępuje przeglądu użytkownika. Duża część wyników wymaga ręcznej weryfikacji.
- Wyniki pomiarów opisane w pracy dotyczą niewielkiej liczby zdjęć, więc należy traktować je
  jako orientacyjne.

## Zbiór danych i model

Modele wytrenowano na własnym zbiorze zdjęć klocków, opisanym w pracy inżynierskiej.
Zbiór jest publicznie dostępny na licencji CC BY 4.0:
https://universe.roboflow.com/-f5nom/lego-scanner

Model chmurowy RF-DETR Small, wytrenowany na tym zbiorze w Roboflow, ma identyfikator
`-f5nom/lego-scanner-5-rfdetr-small-t1`. Model lokalny YOLO26s znajduje się w pliku
`app/src/main/assets/lego_model.tflite`.

## Źródła danych

- [Rebrickable API](https://rebrickable.com/api/v3/docs/) - katalog zestawów i elementów LEGO
- [Zbiór danych LEGO Scanner](https://universe.roboflow.com/-f5nom/lego-scanner) - zdjęcia i adnotacje użyte do trenowania modeli
- [Roboflow Serverless API](https://docs.roboflow.com/guides/run-model-serverless-api) - detekcja obiektów w chmurze
