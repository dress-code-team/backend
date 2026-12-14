-- 취향 탐색에 보여 줄 기본 이미지(CURATED) 24장과 분류별 태그.
-- 파일은 src/main/resources/curated-designs에 있고 /files/designs/curated/** 주소로 내준다.
-- 태그 ID는 태그 사전(style_tags)의 28개 선택지다. 선택지가 고르게 나오도록 조합했다.
-- 이 SQL을 다시 실행해도 이미 있는 이미지와 태그는 건너뛰어 중복으로 들어가지 않는다.
INSERT INTO dress_designs (kind, image_key)
SELECT 'CURATED', seed.image_key
FROM (VALUES
    ROW('designs/curated/curated-01.webp'),
    ROW('designs/curated/curated-02.webp'),
    ROW('designs/curated/curated-03.webp'),
    ROW('designs/curated/curated-04.webp'),
    ROW('designs/curated/curated-05.webp'),
    ROW('designs/curated/curated-06.webp'),
    ROW('designs/curated/curated-07.webp'),
    ROW('designs/curated/curated-08.webp'),
    ROW('designs/curated/curated-09.webp'),
    ROW('designs/curated/curated-10.webp'),
    ROW('designs/curated/curated-11.webp'),
    ROW('designs/curated/curated-12.webp'),
    ROW('designs/curated/curated-13.webp'),
    ROW('designs/curated/curated-14.webp'),
    ROW('designs/curated/curated-15.webp'),
    ROW('designs/curated/curated-16.webp'),
    ROW('designs/curated/curated-17.webp'),
    ROW('designs/curated/curated-18.webp'),
    ROW('designs/curated/curated-19.webp'),
    ROW('designs/curated/curated-20.webp'),
    ROW('designs/curated/curated-21.webp'),
    ROW('designs/curated/curated-22.webp'),
    ROW('designs/curated/curated-23.webp'),
    ROW('designs/curated/curated-24.webp')
) AS seed (image_key)
WHERE NOT EXISTS (
    SELECT 1 FROM dress_designs existing
    WHERE existing.kind = 'CURATED' AND existing.image_key = seed.image_key
)
ORDER BY seed.image_key;

INSERT INTO design_tags (design_id, category_code, tag_id)
SELECT design.design_id, seed.category_code, seed.tag_id
FROM (VALUES
    ROW('designs/curated/curated-01.webp', 'SILHOUETTE', 11), ROW('designs/curated/curated-01.webp', 'MATERIAL', 22), ROW('designs/curated/curated-01.webp', 'NECKLINE', 32), ROW('designs/curated/curated-01.webp', 'SHOULDER', 44), ROW('designs/curated/curated-01.webp', 'WAIST', 53), ROW('designs/curated/curated-01.webp', 'EMBELLISHMENT', 63),
    ROW('designs/curated/curated-02.webp', 'SILHOUETTE', 11), ROW('designs/curated/curated-02.webp', 'MATERIAL', 23), ROW('designs/curated/curated-02.webp', 'NECKLINE', 35), ROW('designs/curated/curated-02.webp', 'SHOULDER', 43), ROW('designs/curated/curated-02.webp', 'WAIST', 54), ROW('designs/curated/curated-02.webp', 'EMBELLISHMENT', 61),
    ROW('designs/curated/curated-03.webp', 'SILHOUETTE', 11), ROW('designs/curated/curated-03.webp', 'MATERIAL', 24), ROW('designs/curated/curated-03.webp', 'NECKLINE', 31), ROW('designs/curated/curated-03.webp', 'SHOULDER', 42), ROW('designs/curated/curated-03.webp', 'WAIST', 52), ROW('designs/curated/curated-03.webp', 'EMBELLISHMENT', 64),
    ROW('designs/curated/curated-04.webp', 'SILHOUETTE', 11), ROW('designs/curated/curated-04.webp', 'MATERIAL', 24), ROW('designs/curated/curated-04.webp', 'NECKLINE', 33), ROW('designs/curated/curated-04.webp', 'SHOULDER', 45), ROW('designs/curated/curated-04.webp', 'WAIST', 51), ROW('designs/curated/curated-04.webp', 'EMBELLISHMENT', 62),
    ROW('designs/curated/curated-05.webp', 'SILHOUETTE', 11), ROW('designs/curated/curated-05.webp', 'MATERIAL', 25), ROW('designs/curated/curated-05.webp', 'NECKLINE', 34), ROW('designs/curated/curated-05.webp', 'SHOULDER', 41), ROW('designs/curated/curated-05.webp', 'WAIST', 54), ROW('designs/curated/curated-05.webp', 'EMBELLISHMENT', 62),
    ROW('designs/curated/curated-06.webp', 'SILHOUETTE', 12), ROW('designs/curated/curated-06.webp', 'MATERIAL', 21), ROW('designs/curated/curated-06.webp', 'NECKLINE', 31), ROW('designs/curated/curated-06.webp', 'SHOULDER', 45), ROW('designs/curated/curated-06.webp', 'WAIST', 54), ROW('designs/curated/curated-06.webp', 'EMBELLISHMENT', 61),
    ROW('designs/curated/curated-07.webp', 'SILHOUETTE', 12), ROW('designs/curated/curated-07.webp', 'MATERIAL', 22), ROW('designs/curated/curated-07.webp', 'NECKLINE', 32), ROW('designs/curated/curated-07.webp', 'SHOULDER', 43), ROW('designs/curated/curated-07.webp', 'WAIST', 52), ROW('designs/curated/curated-07.webp', 'EMBELLISHMENT', 64),
    ROW('designs/curated/curated-08.webp', 'SILHOUETTE', 12), ROW('designs/curated/curated-08.webp', 'MATERIAL', 23), ROW('designs/curated/curated-08.webp', 'NECKLINE', 31), ROW('designs/curated/curated-08.webp', 'SHOULDER', 41), ROW('designs/curated/curated-08.webp', 'WAIST', 53), ROW('designs/curated/curated-08.webp', 'EMBELLISHMENT', 62),
    ROW('designs/curated/curated-09.webp', 'SILHOUETTE', 12), ROW('designs/curated/curated-09.webp', 'MATERIAL', 24), ROW('designs/curated/curated-09.webp', 'NECKLINE', 34), ROW('designs/curated/curated-09.webp', 'SHOULDER', 44), ROW('designs/curated/curated-09.webp', 'WAIST', 53), ROW('designs/curated/curated-09.webp', 'EMBELLISHMENT', 61),
    ROW('designs/curated/curated-10.webp', 'SILHOUETTE', 12), ROW('designs/curated/curated-10.webp', 'MATERIAL', 25), ROW('designs/curated/curated-10.webp', 'NECKLINE', 33), ROW('designs/curated/curated-10.webp', 'SHOULDER', 42), ROW('designs/curated/curated-10.webp', 'WAIST', 54), ROW('designs/curated/curated-10.webp', 'EMBELLISHMENT', 63),
    ROW('designs/curated/curated-11.webp', 'SILHOUETTE', 13), ROW('designs/curated/curated-11.webp', 'MATERIAL', 21), ROW('designs/curated/curated-11.webp', 'NECKLINE', 33), ROW('designs/curated/curated-11.webp', 'SHOULDER', 41), ROW('designs/curated/curated-11.webp', 'WAIST', 52), ROW('designs/curated/curated-11.webp', 'EMBELLISHMENT', 63),
    ROW('designs/curated/curated-12.webp', 'SILHOUETTE', 13), ROW('designs/curated/curated-12.webp', 'MATERIAL', 21), ROW('designs/curated/curated-12.webp', 'NECKLINE', 34), ROW('designs/curated/curated-12.webp', 'SHOULDER', 43), ROW('designs/curated/curated-12.webp', 'WAIST', 53), ROW('designs/curated/curated-12.webp', 'EMBELLISHMENT', 64),
    ROW('designs/curated/curated-13.webp', 'SILHOUETTE', 13), ROW('designs/curated/curated-13.webp', 'MATERIAL', 22), ROW('designs/curated/curated-13.webp', 'NECKLINE', 31), ROW('designs/curated/curated-13.webp', 'SHOULDER', 44), ROW('designs/curated/curated-13.webp', 'WAIST', 54), ROW('designs/curated/curated-13.webp', 'EMBELLISHMENT', 62),
    ROW('designs/curated/curated-14.webp', 'SILHOUETTE', 13), ROW('designs/curated/curated-14.webp', 'MATERIAL', 23), ROW('designs/curated/curated-14.webp', 'NECKLINE', 32), ROW('designs/curated/curated-14.webp', 'SHOULDER', 42), ROW('designs/curated/curated-14.webp', 'WAIST', 52), ROW('designs/curated/curated-14.webp', 'EMBELLISHMENT', 61),
    ROW('designs/curated/curated-15.webp', 'SILHOUETTE', 13), ROW('designs/curated/curated-15.webp', 'MATERIAL', 25), ROW('designs/curated/curated-15.webp', 'NECKLINE', 35), ROW('designs/curated/curated-15.webp', 'SHOULDER', 45), ROW('designs/curated/curated-15.webp', 'WAIST', 53), ROW('designs/curated/curated-15.webp', 'EMBELLISHMENT', 64),
    ROW('designs/curated/curated-16.webp', 'SILHOUETTE', 14), ROW('designs/curated/curated-16.webp', 'MATERIAL', 21), ROW('designs/curated/curated-16.webp', 'NECKLINE', 35), ROW('designs/curated/curated-16.webp', 'SHOULDER', 44), ROW('designs/curated/curated-16.webp', 'WAIST', 52), ROW('designs/curated/curated-16.webp', 'EMBELLISHMENT', 62),
    ROW('designs/curated/curated-17.webp', 'SILHOUETTE', 14), ROW('designs/curated/curated-17.webp', 'MATERIAL', 22), ROW('designs/curated/curated-17.webp', 'NECKLINE', 33), ROW('designs/curated/curated-17.webp', 'SHOULDER', 42), ROW('designs/curated/curated-17.webp', 'WAIST', 53), ROW('designs/curated/curated-17.webp', 'EMBELLISHMENT', 61),
    ROW('designs/curated/curated-18.webp', 'SILHOUETTE', 14), ROW('designs/curated/curated-18.webp', 'MATERIAL', 23), ROW('designs/curated/curated-18.webp', 'NECKLINE', 34), ROW('designs/curated/curated-18.webp', 'SHOULDER', 45), ROW('designs/curated/curated-18.webp', 'WAIST', 52), ROW('designs/curated/curated-18.webp', 'EMBELLISHMENT', 63),
    ROW('designs/curated/curated-19.webp', 'SILHOUETTE', 14), ROW('designs/curated/curated-19.webp', 'MATERIAL', 24), ROW('designs/curated/curated-19.webp', 'NECKLINE', 32), ROW('designs/curated/curated-19.webp', 'SHOULDER', 41), ROW('designs/curated/curated-19.webp', 'WAIST', 54), ROW('designs/curated/curated-19.webp', 'EMBELLISHMENT', 64),
    ROW('designs/curated/curated-20.webp', 'SILHOUETTE', 14), ROW('designs/curated/curated-20.webp', 'MATERIAL', 25), ROW('designs/curated/curated-20.webp', 'NECKLINE', 31), ROW('designs/curated/curated-20.webp', 'SHOULDER', 43), ROW('designs/curated/curated-20.webp', 'WAIST', 51), ROW('designs/curated/curated-20.webp', 'EMBELLISHMENT', 63),
    ROW('designs/curated/curated-21.webp', 'SILHOUETTE', 15), ROW('designs/curated/curated-21.webp', 'MATERIAL', 21), ROW('designs/curated/curated-21.webp', 'NECKLINE', 32), ROW('designs/curated/curated-21.webp', 'SHOULDER', 42), ROW('designs/curated/curated-21.webp', 'WAIST', 51), ROW('designs/curated/curated-21.webp', 'EMBELLISHMENT', 62),
    ROW('designs/curated/curated-22.webp', 'SILHOUETTE', 15), ROW('designs/curated/curated-22.webp', 'MATERIAL', 22), ROW('designs/curated/curated-22.webp', 'NECKLINE', 34), ROW('designs/curated/curated-22.webp', 'SHOULDER', 41), ROW('designs/curated/curated-22.webp', 'WAIST', 51), ROW('designs/curated/curated-22.webp', 'EMBELLISHMENT', 61),
    ROW('designs/curated/curated-23.webp', 'SILHOUETTE', 15), ROW('designs/curated/curated-23.webp', 'MATERIAL', 23), ROW('designs/curated/curated-23.webp', 'NECKLINE', 33), ROW('designs/curated/curated-23.webp', 'SHOULDER', 44), ROW('designs/curated/curated-23.webp', 'WAIST', 51), ROW('designs/curated/curated-23.webp', 'EMBELLISHMENT', 64),
    ROW('designs/curated/curated-24.webp', 'SILHOUETTE', 15), ROW('designs/curated/curated-24.webp', 'MATERIAL', 24), ROW('designs/curated/curated-24.webp', 'NECKLINE', 35), ROW('designs/curated/curated-24.webp', 'SHOULDER', 43), ROW('designs/curated/curated-24.webp', 'WAIST', 51), ROW('designs/curated/curated-24.webp', 'EMBELLISHMENT', 63)
) AS seed (image_key, category_code, tag_id)
JOIN dress_designs design ON design.image_key = seed.image_key AND design.kind = 'CURATED'
WHERE NOT EXISTS (
    SELECT 1 FROM design_tags existing
    WHERE existing.design_id = design.design_id AND existing.category_code = seed.category_code
);
