import React from 'react';
import PropTypes from 'prop-types';
import {useTranslation} from 'react-i18next';
import {PAGE_SIZE} from './useReviewView';
import {formatDate} from './formats';
import ErrorMessage from './ErrorMessage';
import styles from './AccessReview.module.scss';

// The page shows one table at a time
const CAPTION_ID = 'content-reports-access-review-caption';

const Gaps = ({gaps}) => {
    const {t, i18n} = useTranslation('contentReportReact');
    if (gaps.complete) {
        return null;
    }

    return (
        <div className={styles.warning}>
            <strong>{t('accessReview.gaps.title')}</strong>
            <ul>
                {gaps.unreadableEntries > 0 && <li>{t('accessReview.gaps.entries', {number: gaps.unreadableEntries})}</li>}
                {gaps.unreadableTokens > 0 && <li>{t('accessReview.gaps.tokens', {number: gaps.unreadableTokens})}</li>}
                {gaps.lostLogin && <li>{t('accessReview.gaps.logins', {date: formatDate(gaps.lostLogin, i18n.language, true)})}</li>}
                {gaps.unreadableGroups.length > 0 && <li>{t('accessReview.gaps.groups', {groups: gaps.unreadableGroups.join(', ')})}</li>}
            </ul>
        </div>
    );
};

Gaps.propTypes = {
    gaps: PropTypes.shape({
        complete: PropTypes.bool,
        unreadableEntries: PropTypes.number,
        unreadableTokens: PropTypes.number,
        lostLogin: PropTypes.string,
        unreadableGroups: PropTypes.arrayOf(PropTypes.string)
    }).isRequired
};

/** The button stays in the tab order when it has nothing to do: the focus is not lost on the last page. */
const ActionButton = ({label, isOff, onClick}) => (
    <button type="button" className={styles.secondaryButton} aria-disabled={isOff} onClick={isOff ? undefined : onClick}>
        {label}
    </button>
);

ActionButton.propTypes = {
    label: PropTypes.string.isRequired,
    isOff: PropTypes.bool.isRequired,
    onClick: PropTypes.func.isRequired
};

/** The message that a screen reader announces: the region stays, only its text changes. */
const statusOf = ({page, offset, isLoading, isLoaded, isExporting}, emptyText, t) => {
    if (isLoading) {
        return t('accessReview.loading');
    }

    if (isExporting) {
        return t('accessReview.exporting');
    }

    if (!isLoaded) {
        return '';
    }

    const total = page?.total || 0;
    const lines = total > 0 ? t('accessReview.lines', {from: offset + 1, to: Math.min(offset + PAGE_SIZE, total), total}) : emptyText;
    return !page || page.gaps.complete ? lines : `${lines} ${t('accessReview.gaps.title')}`;
};

/** The table of a view, with its pages, its export and its warnings. */
const ReviewResult = ({view, caption, columns, emptyText}) => {
    const {t, i18n} = useTranslation('contentReportReact');
    const {page, offset, error, isLoading, isExporting} = view;
    const total = page?.total || 0;
    const last = Math.min(offset + PAGE_SIZE, total);

    return (
        <div>
            <p className={styles.status} role="status">{statusOf(view, emptyText, t)}</p>
            {error && <ErrorMessage error={error}/>}
            {page && <Gaps gaps={page.gaps}/>}
            {(page || error) && (
                <div className={styles.toolbar}>
                    {page && <span className={styles.hint}>{t('accessReview.readAt', {date: formatDate(page.readAt, i18n.language, true)})}</span>}
                    <button type="button" className={styles.secondaryButton} onClick={view.refresh}>{t('accessReview.refresh')}</button>
                    {total > 0 && <ActionButton label={t('accessReview.export')} isOff={isExporting} onClick={view.exportCsv}/>}
                </div>
            )}
            {page && total > 0 && (
                // The table can be wider than the page: the keyboard scrolls it when it has the focus
                <div className={styles.tableRegion} role="region" aria-busy={isLoading} aria-labelledby={CAPTION_ID} tabIndex={0}>
                    <table className={styles.table}>
                        <caption id={CAPTION_ID}>{caption}</caption>
                        <thead>
                            <tr>{columns.map(column => <th key={column.key} scope="col">{column.label}</th>)}</tr>
                        </thead>
                        <tbody>
                            {page.rows.map((row, index) => (
                                // eslint-disable-next-line react/no-array-index-key
                                <tr key={offset + index}>
                                    {columns.map((column, columnIndex) => columnIndex === 0 ?
                                        <th key={column.key} scope="row">{column.render(row)}</th> :
                                        <td key={column.key}>{column.render(row)}</td>)}
                                </tr>
                            ))}
                        </tbody>
                    </table>
                </div>
            )}
            {total > PAGE_SIZE && (
                <nav className={styles.toolbar} aria-label={t('accessReview.pages')}>
                    <ActionButton label={t('accessReview.previous')} isOff={isLoading || offset === 0} onClick={() => view.goTo(offset - PAGE_SIZE)}/>
                    <span>{t('accessReview.page', {page: (offset / PAGE_SIZE) + 1, pages: Math.ceil(total / PAGE_SIZE)})}</span>
                    <ActionButton label={t('accessReview.next')} isOff={isLoading || last >= total} onClick={() => view.goTo(offset + PAGE_SIZE)}/>
                </nav>
            )}
        </div>
    );
};

ReviewResult.propTypes = {
    view: PropTypes.shape({
        page: PropTypes.object,
        offset: PropTypes.number,
        error: PropTypes.instanceOf(Error),
        isLoading: PropTypes.bool,
        isLoaded: PropTypes.bool,
        isExporting: PropTypes.bool,
        goTo: PropTypes.func,
        refresh: PropTypes.func,
        exportCsv: PropTypes.func
    }).isRequired,
    caption: PropTypes.string.isRequired,
    columns: PropTypes.arrayOf(PropTypes.shape({
        key: PropTypes.string,
        label: PropTypes.string,
        render: PropTypes.func
    })).isRequired,
    emptyText: PropTypes.string.isRequired
};

export default ReviewResult;
