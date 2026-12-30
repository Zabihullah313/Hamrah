# مسیرهای پیشنهادی زیر /api/v1

| بخش | متد | مسیر | نقش |
|---|---|---|---|
| auth | POST | /auth/otp/request | PUBLIC |
| auth | POST | /auth/otp/verify | PUBLIC |
| auth | POST | /auth/refresh | PUBLIC |
| auth | POST | /auth/logout | ALL |
| users | GET | /me | ALL |
| users | PATCH | /me | ALL |
| restaurants | GET | /restaurants | CUSTOMER |
| restaurants | GET | /restaurants/:id/menu | CUSTOMER,RESTAURANT |
| restaurants | GET | /restaurants/me | RESTAURANT |
| restaurants | PATCH | /restaurants/me | RESTAURANT |
| foods | POST | /restaurants/me/foods | RESTAURANT |
| foods | PATCH | /restaurants/me/foods/:id | RESTAURANT |
| foods | DELETE | /restaurants/me/foods/:id | RESTAURANT |
| search | GET | /search | CUSTOMER |
| wallets | GET | /wallet | ALL |
| wallets | POST | /wallet/top-ups | CUSTOMER |
| transactions | GET | /wallet/transactions | ALL |
| notifications | PUT | /devices/:id | ALL |
| notifications | DELETE | /devices/:id | ALL |

PUBLIC یعنی بدون access token. برای refresh ارائه توکن تمدید لازم است. ALL یعنی هر چهار نقش واردشده. مالکیت داده در همه مسیرهای خصوصی بررسی شود.
