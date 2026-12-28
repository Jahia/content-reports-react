const FULL_ADMINISTRATOR = '#full-administrator';

/**
 * @param {string|null} isoDate
 * @param {string} language the language of the page
 * @param {boolean} withTime
 * @returns {string|null} the date for a reader
 */
export const formatDate = (isoDate, language, withTime = false) => {
    if (!isoDate) {
        return null;
    }

    // A day without a time is a day in UTC: another time zone must not change it
    const isDay = isoDate.length === 10;
    return new Intl.DateTimeFormat(language?.replace('_', '-'), {dateStyle: 'medium', ...(withTime && {timeStyle: 'short'}), ...(isDay && {timeZone: 'UTC'})}).format(new Date(isoDate));
};

/** The part of a file name that says which user or role the file is about. */
export const fileNamePart = name => (name || '').replace(/[^\p{L}\p{N}._-]+/gu, '');

export const formatRole = (role, t) => role === FULL_ADMINISTRATOR ? t('accessReview.fullAdministrator') : role;

/** The columns that the entries have in the views by user and by role. */
export const entryColumns = t => [
    {key: 'access', label: t('accessReview.columns.access'), render: row => t(`accessReview.access.${row.access}`)},
    {key: 'nodePath', label: t('accessReview.columns.nodePath'), render: row => row.nodePath},
    {key: 'groupPath', label: t('accessReview.columns.groupPath'), render: row => row.groupPath || t('accessReview.direct')},
    {key: 'workspaces', label: t('accessReview.columns.workspaces'), render: row => row.workspaces.map(name => t(`accessReview.workspaces.${name}`)).join(', ')}
];
