-- SPDX-FileCopyrightText: 2026 Zextras <https://www.zextras.com>
--
-- SPDX-License-Identifier: AGPL-3.0-only
INSERT INTO rosterusers (server, username, jid, nick, subscription, ask, askmessage)
SELECT DISTINCT a.lserver,
                a.luser,
                b.luser || '@' || b.lserver,
                '',
                'B',
                'N',
                ''
FROM muc_light_occupants a
         JOIN muc_light_occupants b
              ON a.room_id = b.room_id
                  AND (a.luser, a.lserver) <> (b.luser, b.lserver)
ON CONFLICT (server, username, jid)
    DO UPDATE SET subscription = 'B',
                  ask          = 'N'
WHERE rosterusers.subscription <> 'B';
