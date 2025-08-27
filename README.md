\# WiFi Analyzer 



Prosta, ale potężna aplikacja na Androida do analizy sieci Wi-Fi. Aplikacja pozwala na monitorowanie aktywnego połączenia, skanowanie otoczenia w poszukiwaniu dostępnych sieci oraz przeglądanie historii pomiarów.



\##  Główne Funkcje



\-   \*\*Monitorowanie Aktywnego Połączenia:\*\* Wyświetla szczegółowe informacje o aktualnie połączonej sieci Wi-Fi, w tym:

&nbsp;   -   SSID (nazwa sieci)

&nbsp;   -   RSSI (siła sygnału)

&nbsp;   -   Prędkość połączenia (Link Speed)

&nbsp;   -   Częstotliwość (Frequency)

\-   \*\*Statystyki w Czasie Rzeczywistym:\*\* Oblicza i wyświetla minimalną, maksymalną oraz średnią siłę sygnału (RSSI) dla aktywnego połączenia.

\-   \*\*Estymacja Odległości:\*\* Oblicza przybliżoną odległość od punktu dostępowego (AP) na podstawie modelu tłumienia sygnału One-Slope.

\-   \*\*Skanowanie Sieci:\*\* Cyklicznie skanuje otoczenie w poszukiwaniu wszystkich dostępnych sieci Wi-Fi i wyświetla je na liście.

\-   \*\*Wizualizacja Danych:\*\* Prezentuje historię siły sygnału (RSSI) dla aktywnego połączenia na interaktywnym wykresie liniowym.

\-   \*\*Historia Pomiarów:\*\* Zapisuje wszystkie pomiary (zarówno z aktywnego połączenia, jak i ze skanowania) w lokalnej bazie danych i wyświetla je na przewijanej liście.

\-   \*\*Zarządzanie Historią:\*\* Umożliwia ręczne dodawanie pomiarów do historii oraz jej całkowite wyczyszczenie.

\-   \*\*Obsługa Uprawnień:\*\* Prowadzi użytkownika przez proces przyznawania niezbędnych uprawnień (lokalizacja) oraz włączania usług systemowych.



\##  Architektura i Technologie



Projekt został zbudowany z wykorzystaniem nowoczesnych komponentów i wzorców architektonicznych zalecanych przez Google.



\-   \*\*Język:\*\* \*\*Kotlin\*\*

\-   \*\*Architektura:\*\* \*\*MVVM (Model-View-ViewModel)\*\*

&nbsp;   -   \*\*View:\*\* `MainActivity` - odpowiedzialna wyłącznie za wyświetlanie danych i obsługę interakcji użytkownika.

&nbsp;   -   \*\*ViewModel:\*\* `MainViewModel` - zawiera całą logikę biznesową, zarządza stanem i komunikuje się z systemem oraz bazą danych.

&nbsp;   -   \*\*Model:\*\* `WifiDataPoint` (klasa danych) oraz `AppDatabase` (baza danych Room).

\-   \*\*Komponenty Android Jetpack:\*\*

&nbsp;   -   \*\*ViewModel:\*\* Do zarządzania logiką i stanem UI w sposób świadomy cyklu życia.

&nbsp;   -   \*\*LiveData:\*\* Do tworzenia obserwowalnych strumieni danych, które automatycznie aktualizują UI.

&nbsp;   -   \*\*Room:\*\* Do zarządzania lokalną bazą danych SQLite w sposób prosty i bezpieczny.

&nbsp;   -   \*\*View Binding:\*\* Do bezpiecznego i wydajnego dostępu do widoków w plikach XML.

\-   \*\*Asynchroniczność:\*\* \*\*Kotlin Coroutines\*\* (`viewModelScope`) do zarządzania zadaniami w tle (operacje na bazie danych, cykliczne odświeżanie) bez blokowania głównego wątku.

\-   \*\*Interfejs Użytkownika (UI):\*\*

&nbsp;   -   \*\*RecyclerView\*\* z `ListAdapter` i `DiffUtil` do wydajnego wyświetlania dynamicznych list.

&nbsp;   -   \*\*Material Components:\*\* Do tworzenia nowoczesnego i estetycznego interfejsu (`MaterialCardView`, `MaterialButton`).

\-   \*\*Wykresy:\*\* \*\*MPAndroidChart\*\* do rysowania interaktywnego wykresu liniowego.

\-   \*\*API Systemowe:\*\*

&nbsp;   -   `ConnectivityManager` z `NetworkCallback` do reaktywnego monitorowania stanu połączenia.

&nbsp;   -   `WifiManager` z `BroadcastReceiver` do inicjowania skanowania i odbierania wyników.



\##  Uruchomienie Projektu



1\.  Sklonuj repozytorium na swój komputer.

2\.  Otwórz projekt w Android Studio.

3\.  Zbuduj i uruchom aplikację na emulatorze lub fizycznym urządzeniu.



\##  Wymagane Uprawnienia



Aplikacja wymaga następujących uprawnień:



\-   `ACCESS\_FINE\_LOCATION`: \*\*Niezbędne do skanowania sieci Wi-Fi.\*\* Od wersji Androida 9 (Pie), Google wymaga tego uprawnienia, aby chronić prywatność użytkowników (informacje o pobliskich sieciach mogą być użyte do określenia lokalizacji).

\-   `CHANGE\_WIFI\_STATE`: Wymagane do programistycznego inicjowania skanowania sieci (`wifiManager.startScan()`).

\-   `ACCESS\_NETWORK\_STATE`: Wymagane do sprawdzania stanu połączeń sieciowych.



Aplikacja prosi również o \*\*włączenie usług lokalizacyjnych\*\* w telefonie, co jest systemowym wymogiem do przeprowadzenia skanowania Wi-Fi.



\##  Wykorzystane Biblioteki



\-   \[Android Jetpack](https://developer.android.com/jetpack) (ViewModel, LiveData, Room, AppCompat)

\-   \[Material Components for Android](https://github.com/material-components/material-components-android)

\-   \[MPAndroidChart](https://github.com/PhilJay/MPAndroidChart)

\-   \[Kotlin Coroutines](https://github.com/Kotlin/kotlinx.coroutines)



---

\*Ten projekt został stworzony w celach edukacyjnych, aby zademonstrować użycie kluczowych komponentów systemu Android i nowoczesnych wzorców architektonicznych.\*

