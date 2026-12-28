import React, {useState} from 'react';
import PropTypes from 'prop-types';
import {useTranslation} from 'react-i18next';
import {ACCESS_REVIEW_ACCOUNTS_QUERY} from '../../../graphql/accessReviewQueries';
import LimitForm from './LimitForm';
import ReviewResult from './ReviewResult';
import {useReviewView} from './useReviewView';
import {formatDate} from './formats';
import styles from './AccessReview.module.scss';

const AccountView = ({executeQuery, unusedAfterDays}) => {
    const {t, i18n} = useTranslation('contentReportReact');
    const [filters, setFilters] = useState({days: unusedAfterDays, isOnly: true});
    const view = useReviewView({
        executeQuery,
        query: ACCESS_REVIEW_ACCOUNTS_QUERY,
        fileName: 'accounts',
        filters: {days: filters.days, onlyUnused: filters.isOnly}
    });
    const yesOrNo = value => t(value ? 'accessReview.yes' : 'accessReview.no');
    const missingUsers = view.page?.missingUsers || [];

    return (
        <>
            <LimitForm daysLabel={t('accessReview.accounts.days')} onlyLabel={t('accessReview.accounts.only')} filters={filters} onApply={setFilters}/>
            {view.page && (
                <p className={styles.info}>
                    {view.page.recordingSince ?
                        t('accessReview.accounts.since', {date: formatDate(view.page.recordingSince, i18n.language), days: filters.days}) :
                        t('accessReview.accounts.notRecording')}
                    {' '}{t('accessReview.accounts.limits')}
                </p>
            )}
            <ReviewResult
                view={view}
                caption={t('accessReview.accounts.caption')}
                emptyText={t('accessReview.accounts.empty')}
                columns={[
                    {key: 'path', label: t('accessReview.columns.user'), render: row => row.path},
                    {key: 'use', label: t('accessReview.columns.use'), render: row => t(`accessReview.uses.${row.use}`)},
                    {key: 'lastLogin', label: t('accessReview.columns.lastLogin'), render: row => formatDate(row.lastLogin, i18n.language) || t('accessReview.accounts.noLogin')},
                    {key: 'created', label: t('accessReview.columns.created'), render: row => formatDate(row.created, i18n.language) || t('accessReview.none')},
                    {key: 'locked', label: t('accessReview.columns.locked'), render: row => yesOrNo(row.locked)},
                    {key: 'external', label: t('accessReview.columns.external'), render: row => yesOrNo(row.external)},
                    {key: 'activeTokens', label: t('accessReview.columns.activeTokens'), render: row => row.activeTokens}
                ]}
            />
            {missingUsers.length > 0 && (
                <details className={styles.details}>
                    <summary>{t('accessReview.accounts.missing', {number: missingUsers.length})}</summary>
                    <p>{t('accessReview.accounts.missingHint')}</p>
                    <ul>{missingUsers.map(path => <li key={path}>{path}</li>)}</ul>
                </details>
            )}
        </>
    );
};

AccountView.propTypes = {
    executeQuery: PropTypes.func.isRequired,
    unusedAfterDays: PropTypes.number.isRequired
};

export default AccountView;
